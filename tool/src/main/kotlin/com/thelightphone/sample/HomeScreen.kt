package com.ubgc.gflp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.random.Random

enum class GflpGame(val title: String, val tagline: String) {
    SNAKE("Snake", "Turn cleanly. Don't clip yourself."),
    FLAPPY("Flappy Bird", "Tap to lift through each gap."),
    METEORS("Meteors", "Slide left or right. Dodge the fall."),
}

enum class SnakeDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

data class GridCell(val x: Int, val y: Int)

data class PipeObstacle(
    val x: Float,
    val gapCenterY: Float,
    val passed: Boolean = false,
)

data class MeteorRock(
    val lane: Int,
    val y: Float,
)

data class GflpUiState(
    val activeGame: GflpGame? = null,
    val snakeBest: Int = 0,
    val flappyBest: Int = 0,
    val meteorsBest: Int = 0,
    val score: Int = 0,
    val gameOver: Boolean = false,
    val snake: Array<GridCell> = arrayOf(GridCell(6, 7), GridCell(5, 7), GridCell(4, 7)),
    val snakeDir: SnakeDir = SnakeDir.RIGHT,
    val food: GridCell = GridCell(10, 7),
    val birdY: Float = 0.5f,
    val birdVelocity: Float = 0f,
    val pipes: Array<PipeObstacle> = emptyArray(),
    val shipLane: Int = 2,
    val meteors: Array<MeteorRock> = emptyArray(),
    val meteorSpawnCounter: Int = 0,
) {
    fun bestFor(game: GflpGame): Int = when (game) {
        GflpGame.SNAKE -> snakeBest
        GflpGame.FLAPPY -> flappyBest
        GflpGame.METEORS -> meteorsBest
    }
}

class HomeScreenViewModel : LightViewModel<Unit>() {
    companion object {
        const val SNAKE_COLS = 14
        const val SNAKE_ROWS = 14
        const val FLAPPY_BIRD_X = 0.25f
        const val FLAPPY_GAP_HALF = 0.16f
        const val FLAPPY_PIPE_WIDTH = 0.11f
        const val METEOR_LANES = 5
    }

    val state = MutableStateFlow(GflpUiState())

    fun openGame(game: GflpGame) {
        state.update { current ->
            when (game) {
                GflpGame.SNAKE -> freshSnakeState(current)
                GflpGame.FLAPPY -> freshFlappyState(current)
                GflpGame.METEORS -> freshMeteorsState(current)
            }
        }
    }

    fun restartActiveGame() {
        val active = state.value.activeGame ?: return
        openGame(active)
    }

    fun returnToCatalog() {
        state.update {
            it.copy(
                activeGame = null,
                score = 0,
                gameOver = false,
            )
        }
    }

    fun turnSnake(nextDir: SnakeDir) {
        state.update { current ->
            if (current.activeGame != GflpGame.SNAKE || current.gameOver) return@update current
            val opposite = current.snakeDir.dx + nextDir.dx == 0 &&
                current.snakeDir.dy + nextDir.dy == 0
            if (opposite) current else current.copy(snakeDir = nextDir)
        }
    }

    fun flapBird() {
        state.update { current ->
            if (current.activeGame != GflpGame.FLAPPY) return@update current
            if (current.gameOver) return@update freshFlappyState(current)
            current.copy(birdVelocity = -0.052f)
        }
    }

    fun moveShip(delta: Int) {
        state.update { current ->
            if (current.activeGame != GflpGame.METEORS || current.gameOver) return@update current
            val nextLane = (current.shipLane + delta).coerceIn(0, METEOR_LANES - 1)
            current.copy(shipLane = nextLane)
        }
    }

    fun stepActiveGame() {
        state.update { current ->
            val game = current.activeGame ?: return@update current
            if (current.gameOver) return@update current
            when (game) {
                GflpGame.SNAKE -> stepSnake(current)
                GflpGame.FLAPPY -> stepFlappy(current)
                GflpGame.METEORS -> stepMeteors(current)
            }
        }
    }

    private fun freshSnakeState(current: GflpUiState): GflpUiState {
        val startSnake = arrayOf(GridCell(6, 7), GridCell(5, 7), GridCell(4, 7))
        return current.copy(
            activeGame = GflpGame.SNAKE,
            score = 0,
            gameOver = false,
            snake = startSnake,
            snakeDir = SnakeDir.RIGHT,
            food = spawnFood(startSnake),
        )
    }

    private fun freshFlappyState(current: GflpUiState): GflpUiState {
        return current.copy(
            activeGame = GflpGame.FLAPPY,
            score = 0,
            gameOver = false,
            birdY = 0.48f,
            birdVelocity = -0.02f,
            pipes = arrayOf(
                PipeObstacle(x = 0.95f, gapCenterY = randomGapCenter()),
                PipeObstacle(x = 1.55f, gapCenterY = randomGapCenter()),
            ),
        )
    }

    private fun freshMeteorsState(current: GflpUiState): GflpUiState {
        return current.copy(
            activeGame = GflpGame.METEORS,
            score = 0,
            gameOver = false,
            shipLane = METEOR_LANES / 2,
            meteors = arrayOf(MeteorRock(lane = Random.nextInt(METEOR_LANES), y = 0.05f)),
            meteorSpawnCounter = 0,
        )
    }

    private fun stepSnake(current: GflpUiState): GflpUiState {
        val head = current.snake.first()
        val nextHead = GridCell(head.x + current.snakeDir.dx, head.y + current.snakeDir.dy)
        val outOfBounds = nextHead.x !in 0 until SNAKE_COLS || nextHead.y !in 0 until SNAKE_ROWS
        val ateFood = nextHead == current.food
        val bodyToCheck = if (ateFood) current.snake.toList() else current.snake.dropLast(1)
        if (outOfBounds || nextHead in bodyToCheck) {
            return current.copy(gameOver = true)
        }
        val nextSnake = (if (ateFood) {
            listOf(nextHead) + current.snake
        } else {
            listOf(nextHead) + current.snake.dropLast(1)
        }).toTypedArray()
        val nextScore = if (ateFood) current.score + 1 else current.score
        val nextFood = if (ateFood) spawnFood(nextSnake) else current.food
        return current.copy(
            snake = nextSnake,
            food = nextFood,
            score = nextScore,
            snakeBest = maxOf(current.snakeBest, nextScore),
        )
    }

    private fun stepFlappy(current: GflpUiState): GflpUiState {
        val nextVelocity = (current.birdVelocity + 0.0085f).coerceAtMost(0.06f)
        val nextBirdY = current.birdY + nextVelocity
        if (nextBirdY <= 0.04f || nextBirdY >= 0.96f) {
            return current.copy(birdY = nextBirdY.coerceIn(0.04f, 0.96f), gameOver = true)
        }
        var nextScore = current.score
        val movedPipes = current.pipes.map { pipe ->
            val nextX = pipe.x - 0.032f
            val scoredNow = !pipe.passed && nextX + FLAPPY_PIPE_WIDTH < FLAPPY_BIRD_X
            if (scoredNow) nextScore += 1
            pipe.copy(x = nextX, passed = pipe.passed || scoredNow)
        }.filter { it.x + FLAPPY_PIPE_WIDTH > -0.05f }.toMutableList()
        val farthestX = movedPipes.maxOfOrNull { it.x } ?: 0.5f
        if (farthestX < 0.72f) {
            movedPipes.add(PipeObstacle(x = farthestX + 0.58f, gapCenterY = randomGapCenter()))
        }
        val hitPipe = movedPipes.any { pipe ->
            val overlapsX = FLAPPY_BIRD_X + 0.025f > pipe.x &&
                FLAPPY_BIRD_X - 0.025f < pipe.x + FLAPPY_PIPE_WIDTH
            val outsideGap = abs(nextBirdY - pipe.gapCenterY) > FLAPPY_GAP_HALF - 0.025f
            overlapsX && outsideGap
        }
        return current.copy(
            birdY = nextBirdY,
            birdVelocity = nextVelocity,
            pipes = movedPipes.toTypedArray(),
            score = nextScore,
            gameOver = hitPipe,
            flappyBest = maxOf(current.flappyBest, nextScore),
        )
    }

    private fun stepMeteors(current: GflpUiState): GflpUiState {
        val speed = (0.065f + (current.score / 25) * 0.008f).coerceAtMost(0.115f)
        var cleared = 0
        val kept = current.meteors.mapNotNull { rock ->
            val nextY = rock.y + speed
            if (nextY > 1.02f) {
                cleared += 1
                null
            } else {
                rock.copy(y = nextY)
            }
        }.toMutableList()
        val nextCounter = current.meteorSpawnCounter + 1
        val spawnEvery = (5 - (current.score / 20)).coerceAtLeast(3)
        val resetCounter = if (nextCounter >= spawnEvery) {
            kept.add(MeteorRock(lane = Random.nextInt(METEOR_LANES), y = 0.04f))
            0
        } else {
            nextCounter
        }
        val hitShip = kept.any { rock ->
            rock.lane == current.shipLane && rock.y in 0.80f..0.95f
        }
        val nextScore = current.score + cleared
        return current.copy(
            meteors = kept.toTypedArray(),
            meteorSpawnCounter = resetCounter,
            score = nextScore,
            gameOver = hitShip,
            meteorsBest = maxOf(current.meteorsBest, nextScore),
        )
    }

    private fun spawnFood(occupied: Array<GridCell>): GridCell {
        val open = buildList {
            for (y in 0 until SNAKE_ROWS) {
                for (x in 0 until SNAKE_COLS) {
                    val cell = GridCell(x, y)
                    if (cell !in occupied) add(cell)
                }
            }
        }
        return if (open.isEmpty()) GridCell(0, 0) else open.random()
    }

    private fun randomGapCenter(): Float {
        return 0.28f + Random.nextFloat() * 0.44f
    }
}

@Composable
private fun inkColor(): Color {
    return if (LightThemeTokens.colors.background.luminance() > 0.5f) {
        Color.Black
    } else {
        Color.White
    }
}

@InitialScreen
class HomeScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, HomeScreenViewModel>(sealedActivity) {
    override val viewModelClass: Class<HomeScreenViewModel>
        get() = HomeScreenViewModel::class.java

    override fun createViewModel(): HomeScreenViewModel {
        return HomeScreenViewModel()
    }

    @Composable
    override fun Content() {
        val ui by viewModel.state.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        LaunchedEffect(ui.activeGame, ui.gameOver) {
            val active = ui.activeGame ?: return@LaunchedEffect
            if (ui.gameOver) return@LaunchedEffect
            val tickMs = when (active) {
                GflpGame.SNAKE -> 210L
                GflpGame.FLAPPY -> 85L
                GflpGame.METEORS -> 115L
            }
            while (true) {
                delay(tickMs)
                viewModel.stepActiveGame()
            }
        }

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background)
                    .padding(24.dp),
            ) {
                val active = ui.activeGame
                if (active == null) {
                    CatalogView(
                        ui = ui,
                        onSelectGame = viewModel::openGame,
                    )
                } else {
                    GameShell(
                        game = active,
                        ui = ui,
                        onBack = viewModel::returnToCatalog,
                        onRestart = viewModel::restartActiveGame,
                        onTurnSnake = viewModel::turnSnake,
                        onFlap = viewModel::flapBird,
                        onMoveShip = viewModel::moveShip,
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogView(
    ui: GflpUiState,
    onSelectGame: (GflpGame) -> Unit,
) {
    val ink = inkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(
            text = "GFLP",
            variant = LightTextVariant.Heading,
        )
        LightIcon(
            icon = LightIcons.SETTINGS,
            modifier = Modifier.lightClickable { LightThemeController.toggle() },
        )
    }
    LightText(
        text = "Games For Light Phone",
        variant = LightTextVariant.Detail,
        lighten = true,
        modifier = Modifier.padding(bottom = 24.dp),
    )
    GflpGame.entries.forEach { game ->
        val best = ui.bestFor(game)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .border(1.dp, ink)
                .lightClickable { onSelectGame(game) }
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LightText(
                    text = game.title,
                    variant = LightTextVariant.Copy,
                )
                LightText(
                    text = "Best " + best,
                    variant = LightTextVariant.Detail,
                    lighten = true,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LightText(
                text = game.tagline,
                variant = LightTextVariant.Detail,
                lighten = true,
            )
        }
    }
}

@Composable
private fun ColumnScope.GameShell(
    game: GflpGame,
    ui: GflpUiState,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onTurnSnake: (SnakeDir) -> Unit,
    onFlap: () -> Unit,
    onMoveShip: (Int) -> Unit,
) {
    val best = ui.bestFor(game)
    val ink = inkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(
            text = "< Menu",
            variant = LightTextVariant.Detail,
            modifier = Modifier
                .lightClickable { onBack() }
                .padding(vertical = 4.dp),
        )
        LightText(
            text = game.title,
            variant = LightTextVariant.Copy,
        )
        LightText(
            text = ui.score.toString() + " / " + best,
            variant = LightTextVariant.Detail,
            lighten = true,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .border(1.dp, ink)
            .let { base ->
                if (game == GflpGame.FLAPPY) base.lightClickable { onFlap() } else base
            },
    ) {
        when (game) {
            GflpGame.SNAKE -> SnakeBoard(ui, ink)
            GflpGame.FLAPPY -> FlappyBoard(ui, ink)
            GflpGame.METEORS -> MeteorsBoard(ui, ink)
        }
        if (ui.gameOver) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(LightThemeTokens.colors.background)
                    .border(1.dp, ink)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LightText(
                    text = "Game Over",
                    variant = LightTextVariant.Copy,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                LightText(
                    text = "Score " + ui.score,
                    variant = LightTextVariant.Detail,
                    lighten = true,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
                LightText(
                    text = "Play Again",
                    variant = LightTextVariant.Copy,
                    modifier = Modifier
                        .border(1.dp, ink)
                        .lightClickable { onRestart() }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    when (game) {
        GflpGame.SNAKE -> SnakePad(onTurnSnake)
        GflpGame.FLAPPY -> {
            LightText(
                text = if (ui.gameOver) "Tap board or here to retry" else "Tap anywhere to flap",
                variant = LightTextVariant.Detail,
                lighten = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ink)
                    .lightClickable { onFlap() }
                    .padding(vertical = 14.dp),
            )
        }
        GflpGame.METEORS -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ControlKey(
                    label = "Left",
                    modifier = Modifier.weight(1f),
                    onClick = { onMoveShip(-1) },
                )
                ControlKey(
                    label = "Right",
                    modifier = Modifier.weight(1f),
                    onClick = { onMoveShip(1) },
                )
            }
        }
    }
}

@Composable
private fun SnakePad(onTurn: (SnakeDir) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            ControlKey(
                label = "Up",
                modifier = Modifier.fillMaxWidth(0.45f),
                onClick = { onTurn(SnakeDir.UP) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ControlKey(
                label = "Left",
                modifier = Modifier.weight(1f),
                onClick = { onTurn(SnakeDir.LEFT) },
            )
            ControlKey(
                label = "Down",
                modifier = Modifier.weight(1f),
                onClick = { onTurn(SnakeDir.DOWN) },
            )
            ControlKey(
                label = "Right",
                modifier = Modifier.weight(1f),
                onClick = { onTurn(SnakeDir.RIGHT) },
            )
        }
    }
}

@Composable
private fun ControlKey(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val ink = inkColor()
    Box(
        modifier = modifier
            .border(1.dp, ink)
            .lightClickable { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        LightText(
            text = label,
            variant = LightTextVariant.Detail,
        )
    }
}

@Composable
private fun SnakeBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cellW = size.width / HomeScreenViewModel.SNAKE_COLS
        val cellH = size.height / HomeScreenViewModel.SNAKE_ROWS
        val inset = 2.dp.toPx()
        drawRect(
            color = ink,
            topLeft = Offset(ui.food.x * cellW + inset, ui.food.y * cellH + inset),
            size = Size(
                (cellW - inset * 2).coerceAtLeast(2f),
                (cellH - inset * 2).coerceAtLeast(2f),
            ),
            style = Stroke(width = 2.dp.toPx()),
        )
        ui.snake.forEachIndexed { index, cell ->
            drawRect(
                color = ink,
                topLeft = Offset(cell.x * cellW + inset, cell.y * cellH + inset),
                size = Size(
                    (cellW - inset * 2).coerceAtLeast(2f),
                    (cellH - inset * 2).coerceAtLeast(2f),
                ),
                style = if (index == 0) Stroke(width = 3.dp.toPx()) else Fill,
            )
        }
    }
}

@Composable
private fun FlappyBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val pipeW = HomeScreenViewModel.FLAPPY_PIPE_WIDTH * size.width
        ui.pipes.forEach { pipe ->
            val px = pipe.x * size.width
            val topH = ((pipe.gapCenterY - HomeScreenViewModel.FLAPPY_GAP_HALF) * size.height)
                .coerceAtLeast(0f)
            val bottomY = ((pipe.gapCenterY + HomeScreenViewModel.FLAPPY_GAP_HALF) * size.height)
                .coerceAtMost(size.height)
            drawRect(color = ink, topLeft = Offset(px, 0f), size = Size(pipeW, topH))
            drawRect(
                color = ink,
                topLeft = Offset(px, bottomY),
                size = Size(pipeW, (size.height - bottomY).coerceAtLeast(0f)),
            )
        }
        val birdSize = 14.dp.toPx()
        drawRect(
            color = ink,
            topLeft = Offset(
                HomeScreenViewModel.FLAPPY_BIRD_X * size.width - birdSize / 2f,
                ui.birdY * size.height - birdSize / 2f,
            ),
            size = Size(birdSize, birdSize),
        )
    }
}

@Composable
private fun MeteorsBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val laneW = size.width / HomeScreenViewModel.METEOR_LANES
        for (lane in 1 until HomeScreenViewModel.METEOR_LANES) {
            val x = lane * laneW
            drawLine(
                color = ink.copy(alpha = 0.2f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
        ui.meteors.forEach { rock ->
            val r = (laneW * 0.24f).coerceAtMost(14.dp.toPx())
            drawCircle(
                color = ink,
                radius = r,
                center = Offset(rock.lane * laneW + laneW / 2f, rock.y * size.height),
                style = Stroke(width = 2.5.dp.toPx()),
            )
        }
        val shipW = laneW * 0.56f
        val shipH = 14.dp.toPx()
        drawRect(
            color = ink,
            topLeft = Offset(
                ui.shipLane * laneW + (laneW - shipW) / 2f,
                size.height * 0.88f - shipH / 2f,
            ),
            size = Size(shipW, shipH),
        )
    }
}
