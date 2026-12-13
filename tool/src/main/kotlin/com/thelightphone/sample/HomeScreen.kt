package com.ubgc.gflp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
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
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class GflpGame(val title: String, val tagline: String, val tickMs: Long) {
    SNAKE("Snake", "Swipe to turn. Eat pips. Don't clip.", 175L),
    FLAPPY("Flappy Bird", "Tap to lift through tight gates.", 75L),
    METEORS("Meteors", "Tap rocks to crack them before impact.", 95L),
    DOOM("DOOM", "Raycast corridors. Turn, step, fire.", 110L),
    PONG("Pong", "Drag or nudge paddle. Outlast CPU.", 65L),
    BREAKOUT("Breakout", "Carve every brick. Keep ball alive.", 65L),
    G2048("2048", "Swipe to merge tiles toward 2048.", 400L),
    MINES("Minesweeper", "Tap clears. Toggle Flag for mines.", 400L),
    TETRIS("Tetris", "Shift, rotate, drop clean lines.", 260L),
    REACT("Reflex", "Wait for solid ink. Tap fast.", 90L),
}

enum class SnakeDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

enum class Rarity(val label: String, val basePps: Double) {
    COMMON("Common", 0.4),
    RARE("Rare", 1.1),
    EPIC("Epic", 2.5),
    MYTHIC("Mythic", 5.5),
}

enum class Mutation(val label: String, val mult: Double) {
    NONE("Pure", 1.0),
    STATIC("Static", 1.35),
    HOLLOW("Hollow", 1.6),
    TWIN("Twin-Head", 1.9),
    ECLIPSE("Eclipse", 2.5),
}

data class MonsterCard(
    val id: Int,
    val name: String,
    val genus: String,
    val rarity: Rarity,
    val mutation: Mutation,
) {
    val pps: Double get() = rarity.basePps * mutation.mult
    val badge: String get() = if (mutation == Mutation.NONE) rarity.label else rarity.label + " / " + mutation.label
}

data class GridCell(val x: Int, val y: Int)
data class PipeObstacle(val x: Float, val gapCenterY: Float, val passed: Boolean = false)
data class MeteorRock(val id: Int, val x: Float, val y: Float, val radius: Float, val hp: Int)
data class ImpEnemy(val id: Int, val x: Float, val y: Float, val hp: Int)
data class Brick(val col: Int, val row: Int, val alive: Boolean)
data class MineCell(val mine: Boolean, val open: Boolean, val flag: Boolean, val adj: Int)

data class GflpUiState(
    val activeGame: GflpGame? = null,
    val showPacks: Boolean = false,
    val bestScores: Map<GflpGame, Int> = emptyMap(),
    val score: Int = 0,
    val gameOver: Boolean = false,
    val playPoints: Double = 25.0,
    val cards: List<MonsterCard> = emptyList(),
    val lastPull: List<MonsterCard> = emptyList(),
    val nextCardId: Int = 1,
    val snake: List<GridCell> = listOf(GridCell(7, 8), GridCell(6, 8), GridCell(5, 8)),
    val snakeDir: SnakeDir = SnakeDir.RIGHT,
    val food: GridCell = GridCell(11, 8),
    val birdY: Float = 0.48f,
    val birdVel: Float = 0f,
    val pipes: List<PipeObstacle> = emptyList(),
    val meteors: List<MeteorRock> = emptyList(),
    val earthHp: Int = 5,
    val meteorTick: Int = 0,
    val nextMeteorId: Int = 1,
    val doomX: Float = 1.5f,
    val doomY: Float = 1.5f,
    val doomAngle: Float = 0f,
    val doomHp: Int = 100,
    val doomFlash: Int = 0,
    val imps: List<ImpEnemy> = emptyList(),
    val pongPlayerX: Float = 0.5f,
    val pongCpuX: Float = 0.5f,
    val pongBallX: Float = 0.5f,
    val pongBallY: Float = 0.5f,
    val pongVx: Float = 0.022f,
    val pongVy: Float = 0.028f,
    val brkPaddleX: Float = 0.5f,
    val brkBallX: Float = 0.5f,
    val brkBallY: Float = 0.72f,
    val brkVx: Float = 0.024f,
    val brkVy: Float = -0.028f,
    val bricks: List<Brick> = emptyList(),
    val board2048: List<Int> = List(16) { 0 },
    val mines: List<MineCell> = emptyList(),
    val mineFlagMode: Boolean = false,
    val tetGrid: List<Int> = List(10 * 16) { 0 },
    val tetKind: Int = 0,
    val tetRot: Int = 0,
    val tetX: Int = 4,
    val tetY: Int = 0,
    val reactReady: Boolean = false,
    val reactWaitTicks: Int = 14,
    val reactElapsedTicks: Int = 0,
    val reactNote: String = "Wait for solid ink",
) {
    val pointsPerSecond: Double get() = 1.0 + cards.sumOf { it.pps }
    fun bestFor(game: GflpGame): Int = bestScores[game] ?: 0
}

class HomeScreenViewModel : LightViewModel<Unit>() {
    companion object {
        const val SNAKE_COLS = 16
        const val SNAKE_ROWS = 16
        const val BIRD_X = 0.25f
        const val GAP_HALF = 0.155f
        const val PIPE_W = 0.11f
        const val MINE_SIZE = 7
        const val TET_W = 10
        const val TET_H = 16
        val DOOM_MAP = arrayOf(
            "1111111111",
            "1000001001",
            "1011000001",
            "1000010001",
            "1000010101",
            "1010000001",
            "1000110001",
            "1000000101",
            "1000000001",
            "1111111111",
        )
        private val MONSTER_NAMES = listOf(
            "Vespera" to "Moth",
            "Cinderjaw" to "Hound",
            "Nullwisp" to "Lantern",
            "Gravelord" to "Beetle",
            "Chalkfiend" to "Stalker",
            "Saltwyrm" to "Eel",
            "Belfryx" to "Gargoyle",
            "Tallowhag" to "Construct",
            "Siltking" to "Toad",
            "Inkseraph" to "Idol",
        )
        private val TET_SHAPES = listOf(
            listOf(listOf(0 to 1, 1 to 1, 2 to 1, 3 to 1), listOf(2 to 0, 2 to 1, 2 to 2, 2 to 3)),
            listOf(listOf(1 to 0, 2 to 0, 1 to 1, 2 to 1)),
            listOf(
                listOf(1 to 0, 0 to 1, 1 to 1, 2 to 1),
                listOf(1 to 0, 1 to 1, 2 to 1, 1 to 2),
                listOf(0 to 1, 1 to 1, 2 to 1, 1 to 2),
                listOf(1 to 0, 0 to 1, 1 to 1, 1 to 2),
            ),
            listOf(
                listOf(0 to 0, 0 to 1, 1 to 1, 2 to 1),
                listOf(1 to 0, 2 to 0, 1 to 1, 1 to 2),
                listOf(0 to 1, 1 to 1, 2 to 1, 2 to 2),
                listOf(1 to 0, 1 to 1, 0 to 2, 1 to 2),
            ),
            listOf(listOf(1 to 0, 2 to 0, 0 to 1, 1 to 1), listOf(1 to 0, 1 to 1, 2 to 1, 2 to 2)),
        )
    }

    val state = MutableStateFlow(GflpUiState())
    private var saveFile: File? = null
    private var loadedFromDisk = false
    private var lastSavedPp = -1

    fun attachSaveDir(dir: File) {
        if (loadedFromDisk) return
        loadedFromDisk = true
        saveFile = File(dir, "gflp_save.txt")
        loadFromDisk()
    }

    fun persistNow() {
        val file = saveFile ?: return
        val cur = state.value
        val lines = buildList {
            add("PP|" + cur.playPoints)
            add("NEXT_ID|" + cur.nextCardId)
            cur.bestScores.forEach { (game, best) ->
                add("BEST|" + game.name + "|" + best)
            }
            cur.cards.forEach { card ->
                add("CARD|" + card.id + "|" + card.name + "|" + card.genus + "|" + card.rarity.name + "|" + card.mutation.name)
            }
        }
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(lines.joinToString("\n"))
            if (!tmp.renameTo(file)) {
                file.writeText(lines.joinToString("\n"))
                tmp.delete()
            }
            lastSavedPp = cur.playPoints.toInt()
        }
    }

    private fun loadFromDisk() {
        val file = saveFile ?: return
        if (!file.exists()) return
        val lines = runCatching { file.readLines() }.getOrNull() ?: return
        var pp = 25.0
        var nextId = 1
        val bests = mutableMapOf<GflpGame, Int>()
        val cards = mutableListOf<MonsterCard>()
        for (line in lines) {
            val parts = line.split("|")
            when (parts.firstOrNull()) {
                "PP" -> pp = parts.getOrNull(1)?.toDoubleOrNull() ?: pp
                "NEXT_ID" -> nextId = parts.getOrNull(1)?.toIntOrNull() ?: nextId
                "BEST" -> {
                    val game = parts.getOrNull(1)?.let { runCatching { GflpGame.valueOf(it) }.getOrNull() }
                    val score = parts.getOrNull(2)?.toIntOrNull()
                    if (game != null && score != null) bests[game] = score
                }
                "CARD" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull() ?: continue
                    val name = parts.getOrNull(2) ?: continue
                    val genus = parts.getOrNull(3) ?: continue
                    val rarity = parts.getOrNull(4)?.let { runCatching { Rarity.valueOf(it) }.getOrNull() } ?: Rarity.COMMON
                    val mutation = parts.getOrNull(5)?.let { runCatching { Mutation.valueOf(it) }.getOrNull() } ?: Mutation.NONE
                    cards.add(MonsterCard(id, name, genus, rarity, mutation))
                }
            }
        }
        val maxId = cards.maxOfOrNull { it.id } ?: 0
        state.update {
            it.copy(
                playPoints = pp,
                nextCardId = maxOf(nextId, maxId + 1),
                bestScores = bests,
                cards = cards.sortedByDescending { c -> c.pps },
            )
        }
        lastSavedPp = pp.toInt()
    }

    fun togglePacks(open: Boolean) {
        state.update { it.copy(showPacks = open, activeGame = if (open) null else it.activeGame) }
        persistNow()
    }

    fun openPack(cost: Int, count: Int, boosted: Boolean) {
        state.update { cur ->
            if (cur.playPoints < cost) return@update cur
            var cid = cur.nextCardId
            val pulled = List(count) {
                val rRoll = Random.nextInt(100)
                val rarity = when {
                    boosted && rRoll < 12 -> Rarity.MYTHIC
                    boosted && rRoll < 38 -> Rarity.EPIC
                    boosted && rRoll < 78 -> Rarity.RARE
                    rRoll < 4 -> Rarity.MYTHIC
                    rRoll < 18 -> Rarity.EPIC
                    rRoll < 48 -> Rarity.RARE
                    else -> Rarity.COMMON
                }
                val mRoll = Random.nextInt(100)
                val mutation = when {
                    mRoll < (if (boosted) 10 else 4) -> Mutation.ECLIPSE
                    mRoll < (if (boosted) 24 else 12) -> Mutation.TWIN
                    mRoll < (if (boosted) 42 else 24) -> Mutation.HOLLOW
                    mRoll < (if (boosted) 64 else 40) -> Mutation.STATIC
                    else -> Mutation.NONE
                }
                val (name, genus) = MONSTER_NAMES.random()
                MonsterCard(cid++, name, genus, rarity, mutation)
            }
            cur.copy(
                playPoints = cur.playPoints - cost,
                cards = (pulled + cur.cards).sortedByDescending { it.pps },
                lastPull = pulled,
                nextCardId = cid,
            )
        }
        persistNow()
    }

    fun openGame(game: GflpGame) {
        state.update { cur ->
            val base = cur.copy(activeGame = game, showPacks = false, score = 0, gameOver = false)
            when (game) {
                GflpGame.SNAKE -> {
                    val s = listOf(GridCell(7, 8), GridCell(6, 8), GridCell(5, 8))
                    base.copy(snake = s, snakeDir = SnakeDir.RIGHT, food = spawnFood(s))
                }
                GflpGame.FLAPPY -> base.copy(
                    birdY = 0.48f,
                    birdVel = -0.02f,
                    pipes = listOf(
                        PipeObstacle(0.95f, randomGap()),
                        PipeObstacle(1.52f, randomGap()),
                    ),
                )
                GflpGame.METEORS -> base.copy(
                    earthHp = 5,
                    meteorTick = 0,
                    meteors = listOf(MeteorRock(cur.nextMeteorId, 0.5f, 0.08f, 0.085f, 2)),
                    nextMeteorId = cur.nextMeteorId + 1,
                )
                GflpGame.DOOM -> base.copy(
                    doomX = 1.5f,
                    doomY = 1.5f,
                    doomAngle = 0.25f,
                    doomHp = 100,
                    doomFlash = 0,
                    imps = spawnImps(),
                )
                GflpGame.PONG -> base.copy(
                    pongPlayerX = 0.5f,
                    pongCpuX = 0.5f,
                    pongBallX = 0.5f,
                    pongBallY = 0.5f,
                    pongVx = 0.022f,
                    pongVy = 0.028f,
                )
                GflpGame.BREAKOUT -> base.copy(
                    brkPaddleX = 0.5f,
                    brkBallX = 0.5f,
                    brkBallY = 0.72f,
                    brkVx = 0.023f,
                    brkVy = -0.029f,
                    bricks = buildList {
                        for (r in 0 until 4) for (c in 0 until 6) add(Brick(c, r, true))
                    },
                )
                GflpGame.G2048 -> base.copy(board2048 = add2048Tile(add2048Tile(List(16) { 0 })))
                GflpGame.MINES -> base.copy(mines = freshMines(), mineFlagMode = false)
                GflpGame.TETRIS -> base.copy(
                    tetGrid = List(TET_W * TET_H) { 0 },
                    tetKind = Random.nextInt(TET_SHAPES.size),
                    tetRot = 0,
                    tetX = 3,
                    tetY = 0,
                )
                GflpGame.REACT -> base.copy(
                    reactReady = false,
                    reactWaitTicks = Random.nextInt(10, 28),
                    reactElapsedTicks = 0,
                    reactNote = "Wait for solid ink",
                )
            }
        }
    }

    fun restartActiveGame() {
        persistNow()
        val g = state.value.activeGame ?: return
        openGame(g)
    }

    fun returnToCatalog() {
        persistNow()
        state.update { it.copy(activeGame = null, score = 0, gameOver = false) }
    }

    fun stepActiveGame() {
        val beforeOver = state.value.gameOver
        val beforeBest = state.value.bestScores
        state.update { cur ->
            val game = cur.activeGame ?: return@update cur
            if (cur.gameOver) return@update cur
            val earned = cur.pointsPerSecond * (game.tickMs / 1000.0)
            val withPts = cur.copy(playPoints = cur.playPoints + earned)
            when (game) {
                GflpGame.SNAKE -> stepSnake(withPts)
                GflpGame.FLAPPY -> stepFlappy(withPts)
                GflpGame.METEORS -> stepMeteors(withPts)
                GflpGame.DOOM -> stepDoom(withPts)
                GflpGame.PONG -> stepPong(withPts)
                GflpGame.BREAKOUT -> stepBreakout(withPts)
                GflpGame.G2048 -> withPts
                GflpGame.MINES -> withPts
                GflpGame.TETRIS -> stepTetris(withPts)
                GflpGame.REACT -> stepReact(withPts)
            }
        }
        val after = state.value
        val ppNow = after.playPoints.toInt()
        if ((!beforeOver && after.gameOver) || after.bestScores != beforeBest || ppNow - lastSavedPp >= 5) {
            persistNow()
        }
    }

    fun turnSnake(next: SnakeDir) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.SNAKE || cur.gameOver) return@update cur
            val opposite = cur.snakeDir.dx + next.dx == 0 && cur.snakeDir.dy + next.dy == 0
            if (opposite) cur else cur.copy(snakeDir = next)
        }
    }

    fun flapBird() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.FLAPPY) return@update cur
            if (cur.gameOver) return@update cur
            cur.copy(birdVel = -0.052f)
        }
    }

    fun tapMeteor(nx: Float, ny: Float) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.METEORS || cur.gameOver) return@update cur
            val hit = cur.meteors.minByOrNull { hypot(it.x - nx, it.y - ny) } ?: return@update cur
            if (hypot(hit.x - nx, hit.y - ny) > hit.radius + 0.11f) return@update cur
            var gained = 0
            val nextList = cur.meteors.mapNotNull { rock ->
                if (rock.id != hit.id) {
                    rock
                } else if (rock.hp > 1) {
                    rock.copy(hp = rock.hp - 1, radius = (rock.radius * 0.86f).coerceAtLeast(0.055f))
                } else {
                    gained = 1
                    null
                }
            }
            val nextScore = cur.score + gained
            cur.copy(
                meteors = nextList,
                score = nextScore,
                playPoints = cur.playPoints + gained * 1.5,
                bestScores = bumpBest(cur.bestScores, GflpGame.METEORS, nextScore),
            )
        }
    }

    fun doomTurn(delta: Float) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.DOOM || cur.gameOver) return@update cur
            cur.copy(doomAngle = cur.doomAngle + delta)
        }
    }

    fun doomMove(step: Float) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.DOOM || cur.gameOver) return@update cur
            val nx = cur.doomX + cos(cur.doomAngle) * step
            val ny = cur.doomY + sin(cur.doomAngle) * step
            val fx = if (!isWall(nx, cur.doomY)) nx else cur.doomX
            val fy = if (!isWall(cur.doomX, ny)) ny else cur.doomY
            cur.copy(doomX = fx, doomY = fy)
        }
    }

    fun doomFire() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.DOOM || cur.gameOver) return@update cur
            val target = cur.imps.filter { imp ->
                val dx = imp.x - cur.doomX
                val dy = imp.y - cur.doomY
                val dist = hypot(dx, dy)
                val diff = wrapAngle(kotlin.math.atan2(dy, dx) - cur.doomAngle)
                dist < 6.5f && abs(diff) < 0.24f && hasLineOfSight(cur.doomX, cur.doomY, imp.x, imp.y)
            }.minByOrNull { hypot(it.x - cur.doomX, it.y - cur.doomY) }
            if (target == null) return@update cur.copy(doomFlash = 2)
            var kill = 0
            var remaining = cur.imps.mapNotNull { imp ->
                if (imp.id != target.id) imp
                else if (imp.hp > 1) imp.copy(hp = imp.hp - 1)
                else {
                    kill = 1
                    null
                }
            }
            if (remaining.isEmpty()) remaining = spawnImps()
            val nextScore = cur.score + kill
            cur.copy(
                doomFlash = 2,
                imps = remaining,
                score = nextScore,
                playPoints = cur.playPoints + kill * 3.0,
                bestScores = bumpBest(cur.bestScores, GflpGame.DOOM, nextScore),
            )
        }
    }

    fun setPongPaddle(nx: Float) {
        state.update { it.copy(pongPlayerX = nx.coerceIn(0.14f, 0.86f)) }
    }

    fun setBreakoutPaddle(nx: Float) {
        state.update { it.copy(brkPaddleX = nx.coerceIn(0.14f, 0.86f)) }
    }

    fun swipe2048(dir: SnakeDir) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.G2048 || cur.gameOver) return@update cur
            val next = cur.board2048.toMutableList()
            var gained = 0
            for (line in 0 until 4) {
                val coords = when (dir) {
                    SnakeDir.LEFT -> List(4) { line * 4 + it }
                    SnakeDir.RIGHT -> List(4) { line * 4 + (3 - it) }
                    SnakeDir.UP -> List(4) { it * 4 + line }
                    SnakeDir.DOWN -> List(4) { (3 - it) * 4 + line }
                }
                val vals = coords.map { next[it] }.filter { it != 0 }.toMutableList()
                val merged = mutableListOf<Int>()
                var i = 0
                while (i < vals.size) {
                    if (i + 1 < vals.size && vals[i] == vals[i + 1]) {
                        val v = vals[i] * 2
                        merged.add(v)
                        gained += v
                        i += 2
                    } else {
                        merged.add(vals[i])
                        i += 1
                    }
                }
                while (merged.size < 4) merged.add(0)
                coords.forEachIndexed { idx, cellIdx -> next[cellIdx] = merged[idx] }
            }
            if (next == cur.board2048) return@update cur
            val withNew = add2048Tile(next)
            val nextScore = cur.score + gained
            cur.copy(
                board2048 = withNew,
                score = nextScore,
                playPoints = cur.playPoints + gained * 0.15,
                gameOver = !canMove2048(withNew),
                bestScores = bumpBest(cur.bestScores, GflpGame.G2048, nextScore),
            )
        }
        persistNow()
    }

    fun toggleMineFlagMode() {
        state.update { it.copy(mineFlagMode = !it.mineFlagMode) }
    }

    fun tapMine(r: Int, c: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.MINES || cur.gameOver) return@update cur
            val idx = r * MINE_SIZE + c
            val cell = cur.mines.getOrNull(idx) ?: return@update cur
            val next = cur.mines.toMutableList()
            if (cur.mineFlagMode) {
                if (!cell.open) next[idx] = cell.copy(flag = !cell.flag)
                return@update cur.copy(mines = next)
            }
            if (cell.flag || cell.open) return@update cur
            if (cell.mine) {
                return@update cur.copy(
                    mines = next.map { if (it.mine) it.copy(open = true) else it },
                    gameOver = true,
                )
            }
            floodOpen(next, r, c)
            val openedSafe = next.count { it.open && !it.mine }
            val totalSafe = next.count { !it.mine }
            cur.copy(
                mines = next,
                score = openedSafe,
                playPoints = cur.playPoints + 1.0,
                gameOver = openedSafe >= totalSafe,
                bestScores = bumpBest(cur.bestScores, GflpGame.MINES, openedSafe),
            )
        }
        persistNow()
    }

    fun tetrisMove(dx: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TETRIS || cur.gameOver) return@update cur
            if (tetFits(cur.tetGrid, cur.tetKind, cur.tetRot, cur.tetX + dx, cur.tetY)) {
                cur.copy(tetX = cur.tetX + dx)
            } else {
                cur
            }
        }
    }

    fun tetrisRotate() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TETRIS || cur.gameOver) return@update cur
            val rots = TET_SHAPES[cur.tetKind].size
            val nr = (cur.tetRot + 1) % rots
            if (tetFits(cur.tetGrid, cur.tetKind, nr, cur.tetX, cur.tetY)) cur.copy(tetRot = nr) else cur
        }
    }

    fun tetrisDrop() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TETRIS || cur.gameOver) return@update cur
            var y = cur.tetY
            while (tetFits(cur.tetGrid, cur.tetKind, cur.tetRot, cur.tetX, y + 1)) y += 1
            lockTetris(cur.copy(tetY = y))
        }
        persistNow()
    }

    fun tapReact() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.REACT || cur.gameOver) return@update cur
            if (!cur.reactReady) {
                return@update cur.copy(gameOver = true, reactNote = "Too early")
            }
            val ms = (cur.reactElapsedTicks * GflpGame.REACT.tickMs).toInt().coerceAtLeast(80)
            val nextScore = cur.score + 1
            cur.copy(
                score = nextScore,
                playPoints = cur.playPoints + 2.5,
                reactReady = false,
                reactWaitTicks = Random.nextInt(10, 26),
                reactElapsedTicks = 0,
                reactNote = ms.toString() + " ms",
                bestScores = bumpBest(cur.bestScores, GflpGame.REACT, nextScore),
            )
        }
        persistNow()
    }

    fun currentTetCells(cur: GflpUiState): List<Pair<Int, Int>> {
        val rots = TET_SHAPES[cur.tetKind]
        return rots[cur.tetRot % rots.size].map { (dx, dy) -> (cur.tetX + dx) to (cur.tetY + dy) }
    }

    private fun stepSnake(cur: GflpUiState): GflpUiState {
        val head = cur.snake.first()
        val next = GridCell(head.x + cur.snakeDir.dx, head.y + cur.snakeDir.dy)
        val ate = next == cur.food
        val body = if (ate) cur.snake else cur.snake.dropLast(1)
        if (next.x !in 0 until SNAKE_COLS || next.y !in 0 until SNAKE_ROWS || next in body) {
            return cur.copy(gameOver = true)
        }
        val nextSnake = if (ate) listOf(next) + cur.snake else listOf(next) + cur.snake.dropLast(1)
        val nextScore = if (ate) cur.score + 1 else cur.score
        return cur.copy(
            snake = nextSnake,
            food = if (ate) spawnFood(nextSnake) else cur.food,
            score = nextScore,
            playPoints = if (ate) cur.playPoints + 2.0 else cur.playPoints,
            bestScores = bumpBest(cur.bestScores, GflpGame.SNAKE, nextScore),
        )
    }

    private fun stepFlappy(cur: GflpUiState): GflpUiState {
        val vel = (cur.birdVel + 0.0085f).coerceAtMost(0.06f)
        val by = cur.birdY + vel
        if (by <= 0.04f || by >= 0.96f) return cur.copy(birdY = by.coerceIn(0.04f, 0.96f), gameOver = true)
        var score = cur.score
        val pipes = cur.pipes.map { p ->
            val nx = p.x - 0.032f
            val passed = !p.passed && nx + PIPE_W < BIRD_X
            if (passed) score += 1
            p.copy(x = nx, passed = p.passed || passed)
        }.filter { it.x + PIPE_W > -0.05f }.toMutableList()
        val far = pipes.maxOfOrNull { it.x } ?: 0.5f
        if (far < 0.72f) pipes.add(PipeObstacle(far + 0.56f, randomGap()))
        val hit = pipes.any { p ->
            BIRD_X + 0.025f > p.x && BIRD_X - 0.025f < p.x + PIPE_W && abs(by - p.gapCenterY) > GAP_HALF - 0.025f
        }
        return cur.copy(
            birdY = by,
            birdVel = vel,
            pipes = pipes,
            score = score,
            gameOver = hit,
            bestScores = bumpBest(cur.bestScores, GflpGame.FLAPPY, score),
        )
    }

    private fun stepMeteors(cur: GflpUiState): GflpUiState {
        var hp = cur.earthHp
        val speed = (0.018f + cur.score * 0.0007f).coerceAtMost(0.042f)
        val kept = cur.meteors.mapNotNull { rock ->
            val ny = rock.y + speed
            if (ny >= 0.92f) {
                hp -= 1
                null
            } else {
                rock.copy(y = ny)
            }
        }.toMutableList()
        var nid = cur.nextMeteorId
        val tick = cur.meteorTick + 1
        val every = (12 - cur.score / 8).coerceAtLeast(6)
        if (tick >= every) {
            kept.add(
                MeteorRock(
                    nid++,
                    0.14f + Random.nextFloat() * 0.72f,
                    0.06f,
                    0.075f + Random.nextFloat() * 0.025f,
                    if (Random.nextBoolean()) 2 else 1,
                ),
            )
        }
        return cur.copy(
            meteors = kept,
            earthHp = hp.coerceAtLeast(0),
            meteorTick = if (tick >= every) 0 else tick,
            nextMeteorId = nid,
            gameOver = hp <= 0,
        )
    }

    private fun stepDoom(cur: GflpUiState): GflpUiState {
        var hp = cur.doomHp
        val moved = cur.imps.map { imp ->
            val dx = cur.doomX - imp.x
            val dy = cur.doomY - imp.y
            val d = hypot(dx, dy).coerceAtLeast(0.01f)
            if (d < 0.72f) {
                hp -= 4
                imp
            } else {
                val nx = imp.x + (dx / d) * 0.045f
                val ny = imp.y + (dy / d) * 0.045f
                imp.copy(
                    x = if (!isWall(nx, imp.y)) nx else imp.x,
                    y = if (!isWall(imp.x, ny)) ny else imp.y,
                )
            }
        }
        return cur.copy(
            imps = moved,
            doomHp = hp.coerceAtLeast(0),
            doomFlash = (cur.doomFlash - 1).coerceAtLeast(0),
            gameOver = hp <= 0,
        )
    }

    private fun stepPong(cur: GflpUiState): GflpUiState {
        var bx = cur.pongBallX + cur.pongVx
        var by = cur.pongBallY + cur.pongVy
        var vx = cur.pongVx
        var vy = cur.pongVy
        var score = cur.score
        val cpu = (cur.pongCpuX + (bx - cur.pongCpuX).coerceIn(-0.024f, 0.024f)).coerceIn(0.14f, 0.86f)
        if (bx <= 0.04f || bx >= 0.96f) {
            vx = -vx
            bx = bx.coerceIn(0.04f, 0.96f)
        }
        if (by <= 0.11f && abs(bx - cpu) < 0.15f && vy < 0f) {
            vy = abs(vy)
        } else if (by <= 0.03f) {
            vy = abs(vy)
            score += 1
        }
        if (by >= 0.89f && abs(bx - cur.pongPlayerX) < 0.16f && vy > 0f) {
            vy = -abs(vy)
            vx += (bx - cur.pongPlayerX) * 0.06f
            score += 1
        }
        return cur.copy(
            pongCpuX = cpu,
            pongBallX = bx,
            pongBallY = by,
            pongVx = vx.coerceIn(-0.045f, 0.045f),
            pongVy = vy,
            score = score,
            gameOver = by > 0.97f,
            bestScores = bumpBest(cur.bestScores, GflpGame.PONG, score),
        )
    }

    private fun stepBreakout(cur: GflpUiState): GflpUiState {
        var bx = cur.brkBallX + cur.brkVx
        var by = cur.brkBallY + cur.brkVy
        var vx = cur.brkVx
        var vy = cur.brkVy
        if (bx <= 0.04f || bx >= 0.96f) {
            vx = -vx
            bx = bx.coerceIn(0.04f, 0.96f)
        }
        if (by <= 0.04f) vy = abs(vy)
        if (by >= 0.89f && abs(bx - cur.brkPaddleX) < 0.16f && vy > 0f) vy = -abs(vy)
        var score = cur.score
        val bricks = cur.bricks.map { b ->
            if (!b.alive) b
            else {
                val l = 0.05f + b.col * 0.15f
                val t = 0.08f + b.row * 0.075f
                if (bx in l..(l + 0.135f) && by in t..(t + 0.055f)) {
                    vy = -vy
                    score += 1
                    b.copy(alive = false)
                } else {
                    b
                }
            }
        }
        val nextBricks = if (bricks.none { it.alive }) bricks.map { it.copy(alive = true) } else bricks
        return cur.copy(
            brkBallX = bx,
            brkBallY = by,
            brkVx = vx,
            brkVy = vy,
            bricks = nextBricks,
            score = score,
            gameOver = by > 0.97f,
            bestScores = bumpBest(cur.bestScores, GflpGame.BREAKOUT, score),
        )
    }

    private fun stepTetris(cur: GflpUiState): GflpUiState {
        return if (tetFits(cur.tetGrid, cur.tetKind, cur.tetRot, cur.tetX, cur.tetY + 1)) {
            cur.copy(tetY = cur.tetY + 1)
        } else {
            lockTetris(cur)
        }
    }

    private fun lockTetris(cur: GflpUiState): GflpUiState {
        val grid = cur.tetGrid.toMutableList()
        currentTetCells(cur).forEach { (x, y) ->
            if (x in 0 until TET_W && y in 0 until TET_H) grid[y * TET_W + x] = 1
        }
        val keptRows = (0 until TET_H)
            .map { r -> grid.subList(r * TET_W, (r + 1) * TET_W).toList() }
            .filter { row -> row.any { it == 0 } }
        val cleared = TET_H - keptRows.size
        val rebuilt = List(cleared * TET_W) { 0 } + keptRows.flatten()
        val nk = Random.nextInt(TET_SHAPES.size)
        val over = !tetFits(rebuilt, nk, 0, 3, 0)
        val nextScore = cur.score + cleared * 10 + 1
        return cur.copy(
            tetGrid = rebuilt,
            tetKind = nk,
            tetRot = 0,
            tetX = 3,
            tetY = 0,
            score = nextScore,
            gameOver = over,
            bestScores = bumpBest(cur.bestScores, GflpGame.TETRIS, nextScore),
        )
    }

    private fun stepReact(cur: GflpUiState): GflpUiState {
        return if (!cur.reactReady) {
            val left = cur.reactWaitTicks - 1
            if (left <= 0) cur.copy(reactReady = true, reactElapsedTicks = 0, reactNote = "TAP NOW")
            else cur.copy(reactWaitTicks = left)
        } else {
            cur.copy(reactElapsedTicks = cur.reactElapsedTicks + 1)
        }
    }

    private fun tetFits(grid: List<Int>, kind: Int, rot: Int, x: Int, y: Int): Boolean {
        val rots = TET_SHAPES[kind]
        return rots[rot % rots.size].all { (dx, dy) ->
            val nx = x + dx
            val ny = y + dy
            nx in 0 until TET_W && ny in 0 until TET_H && grid[ny * TET_W + nx] == 0
        }
    }

    private fun spawnFood(occupied: List<GridCell>): GridCell {
        val open = buildList {
            for (y in 0 until SNAKE_ROWS) for (x in 0 until SNAKE_COLS) {
                val c = GridCell(x, y)
                if (c !in occupied) add(c)
            }
        }
        return if (open.isEmpty()) GridCell(0, 0) else open.random()
    }

    private fun spawnImps(): List<ImpEnemy> = listOf(
        ImpEnemy(1, 4.5f, 2.5f, 2),
        ImpEnemy(2, 7.5f, 4.5f, 2),
        ImpEnemy(3, 3.5f, 7.5f, 3),
    )

    private fun add2048Tile(board: List<Int>): List<Int> {
        val empty = board.indices.filter { board[it] == 0 }
        if (empty.isEmpty()) return board
        val next = board.toMutableList()
        next[empty.random()] = if (Random.nextInt(10) == 0) 4 else 2
        return next
    }

    private fun canMove2048(b: List<Int>): Boolean {
        if (b.any { it == 0 }) return true
        for (r in 0 until 4) for (c in 0 until 4) {
            val v = b[r * 4 + c]
            if (c < 3 && v == b[r * 4 + c + 1]) return true
            if (r < 3 && v == b[(r + 1) * 4 + c]) return true
        }
        return false
    }

    private fun freshMines(): List<MineCell> {
        val mineSet = (0 until MINE_SIZE * MINE_SIZE).shuffled().take(8).toSet()
        return List(MINE_SIZE * MINE_SIZE) { idx ->
            val r = idx / MINE_SIZE
            val c = idx % MINE_SIZE
            var adj = 0
            for (dr in -1..1) for (dc in -1..1) {
                val nr = r + dr
                val nc = c + dc
                if (nr in 0 until MINE_SIZE && nc in 0 until MINE_SIZE && (nr * MINE_SIZE + nc) in mineSet) adj += 1
            }
            MineCell(idx in mineSet, open = false, flag = false, adj = adj)
        }
    }

    private fun floodOpen(list: MutableList<MineCell>, r: Int, c: Int) {
        if (r !in 0 until MINE_SIZE || c !in 0 until MINE_SIZE) return
        val idx = r * MINE_SIZE + c
        val cell = list[idx]
        if (cell.open || cell.flag || cell.mine) return
        list[idx] = cell.copy(open = true)
        if (cell.adj == 0) {
            for (dr in -1..1) for (dc in -1..1) if (dr != 0 || dc != 0) floodOpen(list, r + dr, c + dc)
        }
    }

    private fun randomGap(): Float = 0.28f + Random.nextFloat() * 0.44f

    private fun bumpBest(map: Map<GflpGame, Int>, g: GflpGame, score: Int): Map<GflpGame, Int> {
        return if (score > (map[g] ?: 0)) map + (g to score) else map
    }
}

fun isWall(x: Float, y: Float): Boolean {
    val gx = x.toInt()
    val gy = y.toInt()
    if (gy !in HomeScreenViewModel.DOOM_MAP.indices) return true
    val row = HomeScreenViewModel.DOOM_MAP[gy]
    if (gx !in row.indices) return true
    return row[gx] == '1'
}

fun castRay(ox: Float, oy: Float, angle: Float): Float {
    val dx = cos(angle)
    val dy = sin(angle)
    var d = 0.05f
    while (d < 10f) {
        if (isWall(ox + dx * d, oy + dy * d)) return d
        d += 0.05f
    }
    return 10f
}

fun hasLineOfSight(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
    val dist = hypot(x1 - x0, y1 - y0)
    val angle = kotlin.math.atan2(y1 - y0, x1 - x0)
    return castRay(x0, y0, angle) + 0.2f >= dist
}

fun wrapAngle(a: Float): Float {
    var v = a
    val twoPi = (Math.PI * 2.0).toFloat()
    while (v > Math.PI) v -= twoPi
    while (v < -Math.PI) v += twoPi
    return v
}

@Composable
private fun inkColor(): Color =
    if (LightThemeTokens.colors.background.luminance() > 0.5f) Color.Black else Color.White

@InitialScreen
class HomeScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, HomeScreenViewModel>(sealedActivity) {
    override val viewModelClass: Class<HomeScreenViewModel>
        get() = HomeScreenViewModel::class.java

    override fun createViewModel(): HomeScreenViewModel = HomeScreenViewModel()

    @Composable
    override fun Content() {
        val ui by viewModel.state.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        LaunchedEffect(Unit) {
            viewModel.attachSaveDir(lightContext.filesDir)
        }

        LaunchedEffect(ui.activeGame, ui.gameOver) {
            val active = ui.activeGame ?: return@LaunchedEffect
            if (ui.gameOver) return@LaunchedEffect
            while (true) {
                delay(active.tickMs)
                viewModel.stepActiveGame()
            }
        }

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background)
                    .padding(20.dp),
            ) {
                val active = ui.activeGame
                when {
                    ui.showPacks -> PacksView(
                        ui = ui,
                        onBack = { viewModel.togglePacks(false) },
                        onOpenStandard = { viewModel.openPack(15, 3, false) },
                        onOpenMutant = { viewModel.openPack(40, 4, true) },
                    )
                    active == null -> CatalogView(
                        ui = ui,
                        onSelectGame = viewModel::openGame,
                        onOpenPacks = { viewModel.togglePacks(true) },
                    )
                    else -> GameShell(active, ui, viewModel)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CatalogView(
    ui: GflpUiState,
    onSelectGame: (GflpGame) -> Unit,
    onOpenPacks: () -> Unit,
) {
    val ink = inkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(text = "GFLP", variant = LightTextVariant.Heading)
        LightIcon(
            icon = LightIcons.SETTINGS,
            modifier = Modifier.lightClickable { LightThemeController.toggle() },
        )
    }
    LightText(
        text = "PP " + ui.playPoints.toInt() + "  |  +" + ((ui.pointsPerSecond * 10).toInt() / 10.0) + "/s  |  " + ui.cards.size + " cards",
        variant = LightTextVariant.Detail,
        lighten = true,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .border(1.dp, ink)
            .lightClickable { onOpenPacks() }
            .padding(12.dp),
    ) {
        LightText(text = "Monster Card Packs  >", variant = LightTextVariant.Copy)
    }
    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(GflpGame.entries) { game ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ink)
                    .lightClickable { onSelectGame(game) }
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LightText(text = game.title, variant = LightTextVariant.Copy)
                    LightText(text = "Best " + ui.bestFor(game), variant = LightTextVariant.Detail, lighten = true)
                }
                Spacer(modifier = Modifier.height(3.dp))
                LightText(text = game.tagline, variant = LightTextVariant.Detail, lighten = true)
            }
        }
    }
}

@Composable
private fun ColumnScope.PacksView(
    ui: GflpUiState,
    onBack: () -> Unit,
    onOpenStandard: () -> Unit,
    onOpenMutant: () -> Unit,
) {
    val ink = inkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        LightText(text = "< Games", variant = LightTextVariant.Detail, modifier = Modifier.lightClickable { onBack() })
        LightText(text = "PP " + ui.playPoints.toInt(), variant = LightTextVariant.Copy)
        LightText(text = "+" + ((ui.pointsPerSecond * 10).toInt() / 10.0) + "/s", variant = LightTextVariant.Detail, lighten = true)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ActionKey("Field Pack (15 PP)", Modifier.weight(1f), onOpenStandard)
        ActionKey("Mutant Vat (40 PP)", Modifier.weight(1f), onOpenMutant)
    }
    if (ui.lastPull.isNotEmpty()) {
        LightText(
            text = "Last pull: " + ui.lastPull.joinToString(", ") { it.name + " [" + it.badge + "]" },
            variant = LightTextVariant.Detail,
            lighten = true,
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ui.cards) { card ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ink)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    LightText(text = card.name + " (" + card.genus + ")", variant = LightTextVariant.Copy)
                    LightText(text = card.badge, variant = LightTextVariant.Detail, lighten = true)
                }
                LightText(text = "+" + ((card.pps * 10).toInt() / 10.0) + "/s", variant = LightTextVariant.Detail)
            }
        }
    }
}

@Composable
private fun ColumnScope.GameShell(game: GflpGame, ui: GflpUiState, vm: HomeScreenViewModel) {
    val ink = inkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(text = "< Menu", variant = LightTextVariant.Detail, modifier = Modifier.lightClickable { vm.returnToCatalog() })
        LightText(text = game.title, variant = LightTextVariant.Copy)
        LightText(
            text = ui.score.toString() + " | PP " + ui.playPoints.toInt(),
            variant = LightTextVariant.Detail,
            lighten = true,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .border(1.dp, ink)
            .pointerInput(game) {
                detectTapGestures { offset ->
                    val nx = (offset.x / size.width).coerceIn(0f, 1f)
                    val ny = (offset.y / size.height).coerceIn(0f, 1f)
                    when (game) {
                        GflpGame.FLAPPY -> vm.flapBird()
                        GflpGame.METEORS -> vm.tapMeteor(nx, ny)
                        GflpGame.REACT -> vm.tapReact()
                        GflpGame.MINES -> vm.tapMine(
                            (ny * HomeScreenViewModel.MINE_SIZE).toInt().coerceIn(0, 6),
                            (nx * HomeScreenViewModel.MINE_SIZE).toInt().coerceIn(0, 6),
                        )
                        else -> Unit
                    }
                }
            }
            .pointerInput(game) {
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = {
                        dx = 0f
                        dy = 0f
                    },
                    onDrag = { change, amount ->
                        dx += amount.x
                        dy += amount.y
                        val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                        if (game == GflpGame.PONG) vm.setPongPaddle(nx)
                        if (game == GflpGame.BREAKOUT) vm.setBreakoutPaddle(nx)
                    },
                    onDragEnd = {
                        if (abs(dx) < 28f && abs(dy) < 28f) return@detectDragGestures
                        val dir = if (abs(dx) > abs(dy)) {
                            if (dx > 0) SnakeDir.RIGHT else SnakeDir.LEFT
                        } else {
                            if (dy > 0) SnakeDir.DOWN else SnakeDir.UP
                        }
                        if (game == GflpGame.SNAKE) vm.turnSnake(dir)
                        if (game == GflpGame.G2048) vm.swipe2048(dir)
                    },
                )
            },
    ) {
        when (game) {
            GflpGame.SNAKE -> SnakeBoard(ui, ink)
            GflpGame.FLAPPY -> FlappyBoard(ui, ink)
            GflpGame.METEORS -> MeteorsBoard(ui, ink)
            GflpGame.DOOM -> DoomViewport(ui, ink)
            GflpGame.PONG -> PongBoard(ui, ink)
            GflpGame.BREAKOUT -> BreakoutBoard(ui, ink)
            GflpGame.G2048 -> Grid2048Board(ui, ink)
            GflpGame.MINES -> MinesBoard(ui, ink)
            GflpGame.TETRIS -> TetrisBoard(ui, vm.currentTetCells(ui), ink)
            GflpGame.REACT -> ReactBoard(ui, ink)
        }
        if (ui.gameOver) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(LightThemeTokens.colors.background)
                    .border(1.dp, ink)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LightText(text = "Run Ended", variant = LightTextVariant.Copy, modifier = Modifier.padding(bottom = 6.dp))
                LightText(text = "Score " + ui.score, variant = LightTextVariant.Detail, lighten = true, modifier = Modifier.padding(bottom = 12.dp))
                ActionKey("Play Again", Modifier, vm::restartActiveGame)
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    when (game) {
        GflpGame.SNAKE -> LightText(text = "Swipe anywhere on the grid", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.FLAPPY -> ActionKey("Flap", Modifier.fillMaxWidth(), vm::flapBird)
        GflpGame.METEORS -> LightText(text = "Earth integrity " + ui.earthHp + "/5  |  Tap meteors", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.DOOM -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionKey("Turn L", Modifier.weight(1f)) { vm.doomTurn(-0.24f) }
                ActionKey("Step", Modifier.weight(1f)) { vm.doomMove(0.35f) }
                ActionKey("Turn R", Modifier.weight(1f)) { vm.doomTurn(0.24f) }
            }
            ActionKey("FIRE  (HP " + ui.doomHp + ")", Modifier.fillMaxWidth(), vm::doomFire)
        }
        GflpGame.PONG, GflpGame.BREAKOUT -> LightText(text = "Drag across board to steer", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.G2048 -> LightText(text = "Swipe board to merge tiles", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.MINES -> ActionKey(if (ui.mineFlagMode) "Mode: FLAG" else "Mode: DIG", Modifier.fillMaxWidth(), vm::toggleMineFlagMode)
        GflpGame.TETRIS -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionKey("Left", Modifier.weight(1f)) { vm.tetrisMove(-1) }
            ActionKey("Rot", Modifier.weight(1f), vm::tetrisRotate)
            ActionKey("Drop", Modifier.weight(1f), vm::tetrisDrop)
            ActionKey("Right", Modifier.weight(1f)) { vm.tetrisMove(1) }
        }
        GflpGame.REACT -> LightText(text = ui.reactNote, variant = LightTextVariant.Detail, lighten = true)
    }
}

@Composable
private fun ActionKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    val ink = inkColor()
    Box(
        modifier = modifier
            .border(1.dp, ink)
            .lightClickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        LightText(text = label, variant = LightTextVariant.Detail)
    }
}

@Composable
private fun SnakeBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cw = size.width / HomeScreenViewModel.SNAKE_COLS
        val ch = size.height / HomeScreenViewModel.SNAKE_ROWS
        for (c in 1 until HomeScreenViewModel.SNAKE_COLS) {
            drawLine(ink.copy(alpha = 0.08f), Offset(c * cw, 0f), Offset(c * cw, size.height), 1f)
        }
        for (r in 1 until HomeScreenViewModel.SNAKE_ROWS) {
            drawLine(ink.copy(alpha = 0.08f), Offset(0f, r * ch), Offset(size.width, r * ch), 1f)
        }
        drawCircle(ink, minOf(cw, ch) * 0.34f, Offset((ui.food.x + 0.5f) * cw, (ui.food.y + 0.5f) * ch), style = Stroke(2.dp.toPx()))
        ui.snake.forEachIndexed { idx, cell ->
            val pad = 2.dp.toPx()
            drawRect(
                color = ink,
                topLeft = Offset(cell.x * cw + pad, cell.y * ch + pad),
                size = Size((cw - pad * 2).coerceAtLeast(2f), (ch - pad * 2).coerceAtLeast(2f)),
                style = if (idx == 0) Stroke(3.dp.toPx()) else Fill,
            )
        }
    }
}

@Composable
private fun FlappyBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val pw = HomeScreenViewModel.PIPE_W * size.width
        ui.pipes.forEach { p ->
            val x = p.x * size.width
            val top = ((p.gapCenterY - HomeScreenViewModel.GAP_HALF) * size.height).coerceAtLeast(0f)
            val bot = ((p.gapCenterY + HomeScreenViewModel.GAP_HALF) * size.height).coerceAtMost(size.height)
            drawRect(ink, Offset(x, 0f), Size(pw, top), style = Stroke(2.dp.toPx()))
            drawRect(ink, Offset(x, bot), Size(pw, (size.height - bot).coerceAtLeast(0f)), style = Stroke(2.dp.toPx()))
        }
        val bx = HomeScreenViewModel.BIRD_X * size.width
        val by = ui.birdY * size.height
        val tri = Path().apply {
            moveTo(bx + 10.dp.toPx(), by)
            lineTo(bx - 8.dp.toPx(), by - 6.dp.toPx())
            lineTo(bx - 8.dp.toPx(), by + 6.dp.toPx())
            close()
        }
        drawPath(tri, ink, style = Fill)
    }
}

@Composable
private fun MeteorsBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawLine(ink, Offset(0f, size.height * 0.92f), Offset(size.width, size.height * 0.92f), 2.dp.toPx())
        ui.meteors.forEach { rock ->
            val cx = rock.x * size.width
            val cy = rock.y * size.height
            val r = rock.radius * minOf(size.width, size.height)
            val poly = Path().apply {
                for (i in 0 until 7) {
                    val a = (i / 7.0 * Math.PI * 2.0).toFloat()
                    val rr = r * (if (i % 2 == 0) 1f else 0.78f)
                    val px = cx + cos(a) * rr
                    val py = cy + sin(a) * rr
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(poly, ink, style = if (rock.hp > 1) Fill else Stroke(2.5.dp.toPx()))
        }
    }
}

@Composable
private fun DoomViewport(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val rays = 40
        val fov = 1.05f
        val colW = size.width / rays
        drawLine(ink.copy(alpha = 0.25f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1f)
        for (i in 0 until rays) {
            val rayAngle = ui.doomAngle - fov / 2f + (i.toFloat() / rays) * fov
            val dist = (castRay(ui.doomX, ui.doomY, rayAngle) * cos(rayAngle - ui.doomAngle)).coerceAtLeast(0.25f)
            val wallH = (size.height / dist).coerceAtMost(size.height)
            val top = (size.height - wallH) / 2f
            val shade = (1f - dist / 8f).coerceIn(0.18f, 0.9f)
            drawRect(ink.copy(alpha = shade), Offset(i * colW, top), Size(colW + 0.5f, wallH))
        }
        ui.imps.forEach { imp ->
            val dx = imp.x - ui.doomX
            val dy = imp.y - ui.doomY
            val dist = hypot(dx, dy).coerceAtLeast(0.3f)
            val diff = wrapAngle(kotlin.math.atan2(dy, dx) - ui.doomAngle)
            if (abs(diff) < fov * 0.6f && hasLineOfSight(ui.doomX, ui.doomY, imp.x, imp.y)) {
                val sx = (0.5f + diff / fov) * size.width
                val h = (size.height * 0.55f / dist).coerceIn(14f, size.height * 0.7f)
                val w = h * 0.65f
                drawRect(ink, Offset(sx - w / 2f, size.height / 2f - h / 2f), Size(w, h), style = Stroke(3.dp.toPx()))
                drawCircle(ink, w * 0.14f, Offset(sx - w * 0.18f, size.height / 2f - h * 0.15f))
                drawCircle(ink, w * 0.14f, Offset(sx + w * 0.18f, size.height / 2f - h * 0.15f))
            }
        }
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawLine(ink, Offset(cx - 10.dp.toPx(), cy), Offset(cx + 10.dp.toPx(), cy), 2.dp.toPx())
        drawLine(ink, Offset(cx, cy - 10.dp.toPx()), Offset(cx, cy + 10.dp.toPx()), 2.dp.toPx())
        if (ui.doomFlash > 0) {
            drawLine(ink, Offset(cx, size.height), Offset(cx, cy), 4.dp.toPx())
        }
    }
}

@Composable
private fun PongBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val pw = size.width * 0.24f
        val ph = 8.dp.toPx()
        drawRect(ink, Offset(ui.pongCpuX * size.width - pw / 2f, size.height * 0.08f), Size(pw, ph))
        drawRect(ink, Offset(ui.pongPlayerX * size.width - pw / 2f, size.height * 0.90f), Size(pw, ph))
        drawCircle(ink, 6.dp.toPx(), Offset(ui.pongBallX * size.width, ui.pongBallY * size.height))
    }
}

@Composable
private fun BreakoutBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        ui.bricks.filter { it.alive }.forEach { b ->
            val l = (0.05f + b.col * 0.15f) * size.width
            val t = (0.08f + b.row * 0.075f) * size.height
            drawRect(ink, Offset(l, t), Size(0.135f * size.width, 0.055f * size.height), style = Stroke(2.dp.toPx()))
        }
        val pw = size.width * 0.24f
        drawRect(ink, Offset(ui.brkPaddleX * size.width - pw / 2f, size.height * 0.90f), Size(pw, 8.dp.toPx()))
        drawCircle(ink, 6.dp.toPx(), Offset(ui.brkBallX * size.width, ui.brkBallY * size.height))
    }
}

@Composable
private fun Grid2048Board(ui: GflpUiState, ink: Color) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (r in 0 until 4) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in 0 until 4) {
                    val v = ui.board2048[r * 4 + c]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .border(1.dp, ink),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (v > 0) LightText(text = v.toString(), variant = LightTextVariant.Copy)
                    }
                }
            }
        }
    }
}

@Composable
private fun MinesBoard(ui: GflpUiState, ink: Color) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (r in 0 until HomeScreenViewModel.MINE_SIZE) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (c in 0 until HomeScreenViewModel.MINE_SIZE) {
                    val cell = ui.mines.getOrNull(r * HomeScreenViewModel.MINE_SIZE + c)
                    val label = when {
                        cell == null -> ""
                        cell.open && cell.mine -> "*"
                        cell.open && cell.adj > 0 -> cell.adj.toString()
                        cell.open -> "."
                        cell.flag -> "F"
                        else -> ""
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .border(1.dp, ink.copy(alpha = if (cell?.open == true) 0.35f else 1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (label.isNotEmpty()) LightText(text = label, variant = LightTextVariant.Detail)
                    }
                }
            }
        }
    }
}

@Composable
private fun TetrisBoard(ui: GflpUiState, activeCells: List<Pair<Int, Int>>, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cw = size.width / HomeScreenViewModel.TET_W
        val ch = size.height / HomeScreenViewModel.TET_H
        for (y in 0 until HomeScreenViewModel.TET_H) {
            for (x in 0 until HomeScreenViewModel.TET_W) {
                if (ui.tetGrid[y * HomeScreenViewModel.TET_W + x] != 0) {
                    drawRect(ink, Offset(x * cw + 1f, y * ch + 1f), Size(cw - 2f, ch - 2f))
                }
            }
        }
        activeCells.forEach { (x, y) ->
            if (x in 0 until HomeScreenViewModel.TET_W && y in 0 until HomeScreenViewModel.TET_H) {
                drawRect(ink, Offset(x * cw + 1f, y * ch + 1f), Size(cw - 2f, ch - 2f), style = Stroke(2.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun ReactBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (ui.reactReady) {
            drawRect(ink, Offset.Zero, size)
        } else {
            drawCircle(ink, minOf(size.width, size.height) * 0.16f, center, style = Stroke(2.dp.toPx()))
        }
    }
}
