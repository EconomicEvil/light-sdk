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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class HubTab(val label: String) {
    NONE("Games"),
    STOCKS("Stocks"),
    CASINO("Casino"),
    RACES("Races"),
}

enum class GflpGame(val title: String, val tagline: String, val tickMs: Long) {
    SNAKE("Snake", "Swipe to turn. Eat pips. Don't clip.", 175L),
    FLAPPY("Flappy Bird", "Tap to lift through tight gates.", 75L),
    METEORS("Meteors", "Tap rocks to crack them before impact.", 95L),
    DOOM("DOOM", "Raycast corridors. Turn, step, fire.", 110L),
    PONG("Pong", "Drag paddle. Outlast CPU.", 65L),
    BREAKOUT("Breakout", "Carve every brick. Keep ball alive.", 65L),
    G2048("2048", "Swipe to merge tiles toward 2048.", 400L),
    MINES("Minesweeper", "Tap clears. Toggle Flag for mines.", 400L),
    TETRIS("Tetris", "Shift, rotate, drop clean lines.", 260L),
    DINO("Dino Run", "Tap to leap over incoming cacti.", 65L),
    INVADERS("Space Invaders", "Drag ship. Auto-fire at aliens.", 85L),
    CONNECT4("Connect 4", "Tap a column to drop. Beat CPU.", 350L),
    TICTACTOE("Tic-Tac-Toe", "Three in a row against CPU.", 350L),
    SIMON("Simon", "Watch the flash. Repeat the order.", 450L),
    MEMORY("Memory", "Flip pairs to clear the 4x4 board.", 350L),
    LIGHTS("Lights Out", "Tap tiles to switch all lights off.", 350L),
    DODGE("Dodge", "Drag left or right. Avoid falling blocks.", 70L),
    WHACK("Whack-a-Mole", "Tap popping targets before they drop.", 140L),
    FROGGER("Frogger", "Swipe to cross traffic to the top.", 160L),
    STACKER("Stacker", "Tap to stop the bar on the stack.", 65L),
}

enum class SnakeDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
}

data class GridCell(val x: Int, val y: Int)
data class PipeObstacle(val x: Float, val gapCenterY: Float, val passed: Boolean = false)
data class MeteorRock(val id: Int, val x: Float, val y: Float, val radius: Float, val hp: Int)
data class ImpEnemy(val id: Int, val x: Float, val y: Float, val hp: Int)
data class Brick(val col: Int, val row: Int, val alive: Boolean)
data class MineCell(val mine: Boolean, val open: Boolean, val flag: Boolean, val adj: Int)
data class StockInfo(val ticker: String, val price: Int, val shares: Int, val delta: Int = 0)
data class FallingBlock(val x: Float, val y: Float, val w: Float)
data class Alien(val x: Float, val y: Float, val alive: Boolean)
data class Bullet(val x: Float, val y: Float)
data class FrogCar(val row: Int, val x: Float, val speed: Float)

data class GflpUiState(
    val activeGame: GflpGame? = null,
    val hubTab: HubTab = HubTab.NONE,
    val bestScores: Map<GflpGame, Int> = emptyMap(),
    val score: Int = 0,
    val gameOver: Boolean = false,
    val playPoints: Double = 25.0,
    val stocks: List<StockInfo> = listOf(
        StockInfo("INK", 12, 0),
        StockInfo("BYTE", 25, 0),
        StockInfo("VOLT", 48, 0),
    ),
    val bjBet: Int = 10,
    val bjActive: Boolean = false,
    val bjPlayer: List<Int> = emptyList(),
    val bjDealer: List<Int> = emptyList(),
    val bjNote: String = "Place a bet and deal",
    val diceNote: String = "Roll 4-6 to double your bet",
    val raceBet: Int = 10,
    val racePick: Int = 0,
    val raceRunning: Boolean = false,
    val racePos: List<Float> = listOf(0f, 0f, 0f, 0f),
    val raceNote: String = "Pick a runner (pays 3x)",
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
    val dinoY: Float = 0f,
    val dinoVel: Float = 0f,
    val cacti: List<Float> = emptyList(),
    val invShipX: Float = 0.5f,
    val invAliens: List<Alien> = emptyList(),
    val invDir: Float = 0.015f,
    val invBullets: List<Bullet> = emptyList(),
    val invFireTick: Int = 0,
    val c4Board: List<Int> = List(42) { 0 },
    val c4Note: String = "Your turn",
    val tttBoard: List<Int> = List(9) { 0 },
    val tttNote: String = "Tap a square",
    val simonSeq: List<Int> = emptyList(),
    val simonShowIdx: Int = -1,
    val simonInputIdx: Int = 0,
    val simonLit: Int = -1,
    val memVals: List<Int> = emptyList(),
    val memMatched: List<Boolean> = List(16) { false },
    val memOpen: List<Int> = emptyList(),
    val lights: List<Boolean> = List(25) { false },
    val dodgeX: Float = 0.5f,
    val dodgeBlocks: List<FallingBlock> = emptyList(),
    val dodgeTick: Int = 0,
    val moleIdx: Int = -1,
    val moleTtl: Int = 0,
    val moleMisses: Int = 0,
    val frogX: Int = 3,
    val frogY: Int = 6,
    val frogCars: List<FrogCar> = emptyList(),
    val stackRows: List<Pair<Float, Float>> = emptyList(),
    val stackCurX: Float = 0.25f,
    val stackCurW: Float = 0.45f,
    val stackDir: Float = 0.025f,
) {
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
        val RACERS = listOf("INKJET", "PIXEL", "MONO", "BYTE")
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
            cur.bestScores.forEach { (game, best) ->
                add("BEST|" + game.name + "|" + best)
            }
            cur.stocks.forEach { s ->
                add("STOCK|" + s.ticker + "|" + s.price + "|" + s.shares)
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
        val bests = mutableMapOf<GflpGame, Int>()
        val stockMap = state.value.stocks.associateBy { it.ticker }.toMutableMap()
        for (line in lines) {
            val parts = line.split("|")
            when (parts.firstOrNull()) {
                "PP" -> pp = parts.getOrNull(1)?.toDoubleOrNull() ?: pp
                "BEST" -> {
                    val game = parts.getOrNull(1)?.let { runCatching { GflpGame.valueOf(it) }.getOrNull() }
                    val score = parts.getOrNull(2)?.toIntOrNull()
                    if (game != null && score != null) bests[game] = score
                }
                "STOCK" -> {
                    val ticker = parts.getOrNull(1) ?: continue
                    val price = parts.getOrNull(2)?.toIntOrNull() ?: continue
                    val shares = parts.getOrNull(3)?.toIntOrNull() ?: continue
                    stockMap[ticker] = StockInfo(ticker, price.coerceIn(4, 250), shares.coerceAtLeast(0))
                }
            }
        }
        state.update {
            it.copy(
                playPoints = pp,
                bestScores = bests,
                stocks = stockMap.values.toList(),
            )
        }
        lastSavedPp = pp.toInt()
    }

    fun setHubTab(tab: HubTab) {
        state.update { it.copy(hubTab = tab, activeGame = null) }
    }

    fun tickMarket() {
        state.update { cur ->
            val updated = cur.stocks.map { s ->
                val move = Random.nextInt(-5, 6)
                val np = (s.price + move).coerceIn(4, 250)
                s.copy(price = np, delta = np - s.price)
            }
            cur.copy(stocks = updated)
        }
    }

    fun buyStock(ticker: String) {
        state.update { cur ->
            val s = cur.stocks.firstOrNull { it.ticker == ticker } ?: return@update cur
            if (cur.playPoints < s.price) return@update cur
            cur.copy(
                playPoints = cur.playPoints - s.price,
                stocks = cur.stocks.map { if (it.ticker == ticker) it.copy(shares = it.shares + 1) else it },
            )
        }
        persistNow()
    }

    fun sellStock(ticker: String) {
        state.update { cur ->
            val s = cur.stocks.firstOrNull { it.ticker == ticker } ?: return@update cur
            if (s.shares <= 0) return@update cur
            cur.copy(
                playPoints = cur.playPoints + s.price,
                stocks = cur.stocks.map { if (it.ticker == ticker) it.copy(shares = it.shares - 1) else it },
            )
        }
        persistNow()
    }

    fun adjustBjBet(delta: Int) {
        state.update { cur ->
            if (cur.bjActive) return@update cur
            cur.copy(bjBet = (cur.bjBet + delta).coerceIn(5, 100))
        }
    }

    private fun drawCard(): Int = Random.nextInt(2, 12)

    private fun handTotal(cards: List<Int>): Int {
        var total = cards.sum()
        var aces = cards.count { it == 11 }
        while (total > 21 && aces > 0) {
            total -= 10
            aces -= 1
        }
        return total
    }

    fun bjDeal() {
        state.update { cur ->
            if (cur.bjActive || cur.playPoints < cur.bjBet) return@update cur
            val p = listOf(drawCard(), drawCard())
            val d = listOf(drawCard(), drawCard())
            val pTot = handTotal(p)
            if (pTot == 21) {
                val win = (cur.bjBet * 2.5).toInt()
                cur.copy(
                    playPoints = cur.playPoints - cur.bjBet + win,
                    bjPlayer = p,
                    bjDealer = d,
                    bjActive = false,
                    bjNote = "Blackjack! +" + (win - cur.bjBet) + " PP",
                )
            } else {
                cur.copy(
                    playPoints = cur.playPoints - cur.bjBet,
                    bjPlayer = p,
                    bjDealer = d,
                    bjActive = true,
                    bjNote = "Hit or Stand?",
                )
            }
        }
        persistNow()
    }

    fun bjHit() {
        state.update { cur ->
            if (!cur.bjActive) return@update cur
            val np = cur.bjPlayer + drawCard()
            val tot = handTotal(np)
            if (tot > 21) {
                cur.copy(bjPlayer = np, bjActive = false, bjNote = "Bust (" + tot + "). Lost " + cur.bjBet + " PP")
            } else {
                cur.copy(bjPlayer = np, bjNote = "Total: " + tot)
            }
        }
        persistNow()
    }

    fun bjStand() {
        state.update { cur ->
            if (!cur.bjActive) return@update cur
            val dealer = cur.bjDealer.toMutableList()
            while (handTotal(dealer) < 17) dealer.add(drawCard())
            val pTot = handTotal(cur.bjPlayer)
            val dTot = handTotal(dealer)
            val (payout, msg) = when {
                dTot > 21 || pTot > dTot -> (cur.bjBet * 2) to ("Win! +" + cur.bjBet + " PP (D:" + dTot + ")")
                pTot == dTot -> cur.bjBet to ("Push. Bet returned (D:" + dTot + ")")
                else -> 0 to ("Dealer wins (" + dTot + " vs " + pTot + ")")
            }
            cur.copy(
                playPoints = cur.playPoints + payout,
                bjDealer = dealer,
                bjActive = false,
                bjNote = msg,
            )
        }
        persistNow()
    }

    fun rollDice() {
        state.update { cur ->
            val bet = cur.bjBet
            if (cur.playPoints < bet) return@update cur.copy(diceNote = "Not enough PP")
            val roll = Random.nextInt(1, 7)
            if (roll >= 4) {
                cur.copy(playPoints = cur.playPoints + bet, diceNote = "Rolled " + roll + "! Won +" + bet + " PP")
            } else {
                cur.copy(playPoints = cur.playPoints - bet, diceNote = "Rolled " + roll + ". Lost " + bet + " PP")
            }
        }
        persistNow()
    }

    fun pickRacer(idx: Int) {
        state.update { if (it.raceRunning) it else it.copy(racePick = idx) }
    }

    fun adjustRaceBet(delta: Int) {
        state.update { if (it.raceRunning) it else it.copy(raceBet = (it.raceBet + delta).coerceIn(5, 100)) }
    }

    fun startRace() {
        state.update { cur ->
            if (cur.raceRunning || cur.playPoints < cur.raceBet) return@update cur
            cur.copy(
                playPoints = cur.playPoints - cur.raceBet,
                raceRunning = true,
                racePos = listOf(0f, 0f, 0f, 0f),
                raceNote = "Racing...",
            )
        }
        persistNow()
    }

    fun stepRace() {
        val wasRunning = state.value.raceRunning
        state.update { cur ->
            if (!cur.raceRunning) return@update cur
            val nextPos = cur.racePos.map { (it + 0.02f + Random.nextFloat() * 0.07f).coerceAtMost(1f) }
            val winner = nextPos.indexOfFirst { it >= 1f }
            if (winner >= 0) {
                val won = winner == cur.racePick
                val payout = if (won) cur.raceBet * 3 else 0
                cur.copy(
                    racePos = nextPos,
                    raceRunning = false,
                    playPoints = cur.playPoints + payout,
                    raceNote = if (won) RACERS[winner] + " won! +" + (payout - cur.raceBet) + " PP"
                    else RACERS[winner] + " won. Better luck next race.",
                )
            } else {
                cur.copy(racePos = nextPos)
            }
        }
        if (wasRunning && !state.value.raceRunning) persistNow()
    }

    fun openGame(game: GflpGame) {
        state.update { cur ->
            val base = cur.copy(activeGame = game, hubTab = HubTab.NONE, score = 0, gameOver = false)
            when (game) {
                GflpGame.SNAKE -> {
                    val s = listOf(GridCell(7, 8), GridCell(6, 8), GridCell(5, 8))
                    base.copy(snake = s, snakeDir = SnakeDir.RIGHT, food = spawnFood(s))
                }
                GflpGame.FLAPPY -> base.copy(
                    birdY = 0.48f,
                    birdVel = -0.02f,
                    pipes = listOf(PipeObstacle(0.95f, randomGap()), PipeObstacle(1.52f, randomGap())),
                )
                GflpGame.METEORS -> base.copy(
                    earthHp = 5,
                    meteorTick = 0,
                    meteors = listOf(MeteorRock(cur.nextMeteorId, 0.5f, 0.08f, 0.085f, 2)),
                    nextMeteorId = cur.nextMeteorId + 1,
                )
                GflpGame.DOOM -> base.copy(doomX = 1.5f, doomY = 1.5f, doomAngle = 0.25f, doomHp = 100, doomFlash = 0, imps = spawnImps())
                GflpGame.PONG -> base.copy(pongPlayerX = 0.5f, pongCpuX = 0.5f, pongBallX = 0.5f, pongBallY = 0.5f, pongVx = 0.022f, pongVy = 0.028f)
                GflpGame.BREAKOUT -> base.copy(
                    brkPaddleX = 0.5f,
                    brkBallX = 0.5f,
                    brkBallY = 0.72f,
                    brkVx = 0.023f,
                    brkVy = -0.029f,
                    bricks = buildList { for (r in 0 until 4) for (c in 0 until 6) add(Brick(c, r, true)) },
                )
                GflpGame.G2048 -> base.copy(board2048 = add2048Tile(add2048Tile(List(16) { 0 })))
                GflpGame.MINES -> base.copy(mines = freshMines(), mineFlagMode = false)
                GflpGame.TETRIS -> base.copy(tetGrid = List(TET_W * TET_H) { 0 }, tetKind = Random.nextInt(TET_SHAPES.size), tetRot = 0, tetX = 3, tetY = 0)
                GflpGame.DINO -> base.copy(dinoY = 0f, dinoVel = 0f, cacti = listOf(1.1f))
                GflpGame.INVADERS -> base.copy(
                    invShipX = 0.5f,
                    invAliens = buildList {
                        for (r in 0 until 3) for (c in 0 until 6) add(Alien(0.14f + c * 0.14f, 0.12f + r * 0.1f, true))
                    },
                    invDir = 0.015f,
                    invBullets = emptyList(),
                    invFireTick = 0,
                )
                GflpGame.CONNECT4 -> base.copy(c4Board = List(42) { 0 }, c4Note = "Your turn")
                GflpGame.TICTACTOE -> base.copy(tttBoard = List(9) { 0 }, tttNote = "Tap a square")
                GflpGame.SIMON -> base.copy(simonSeq = listOf(Random.nextInt(4)), simonShowIdx = 0, simonInputIdx = 0, simonLit = -1)
                GflpGame.MEMORY -> {
                    val vals = (1..8).flatMap { listOf(it, it) }.shuffled()
                    base.copy(memVals = vals, memMatched = List(16) { false }, memOpen = emptyList())
                }
                GflpGame.LIGHTS -> base.copy(lights = freshLights())
                GflpGame.DODGE -> base.copy(dodgeX = 0.5f, dodgeBlocks = emptyList(), dodgeTick = 0)
                GflpGame.WHACK -> base.copy(moleIdx = Random.nextInt(9), moleTtl = 10, moleMisses = 0)
                GflpGame.FROGGER -> base.copy(
                    frogX = 3,
                    frogY = 6,
                    frogCars = listOf(
                        FrogCar(1, 0.1f, 0.05f), FrogCar(1, 0.6f, 0.05f),
                        FrogCar(2, 0.8f, -0.04f), FrogCar(2, 0.3f, -0.04f),
                        FrogCar(3, 0.2f, 0.06f),
                        FrogCar(4, 0.7f, -0.05f), FrogCar(4, 0.2f, -0.05f),
                        FrogCar(5, 0.4f, 0.04f),
                    ),
                )
                GflpGame.STACKER -> base.copy(
                    stackRows = listOf(0.25f to 0.5f),
                    stackCurX = 0.05f,
                    stackCurW = 0.5f,
                    stackDir = 0.028f,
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
            val earned = game.tickMs / 1000.0
            val withPts = cur.copy(playPoints = cur.playPoints + earned)
            when (game) {
                GflpGame.SNAKE -> stepSnake(withPts)
                GflpGame.FLAPPY -> stepFlappy(withPts)
                GflpGame.METEORS -> stepMeteors(withPts)
                GflpGame.DOOM -> stepDoom(withPts)
                GflpGame.PONG -> stepPong(withPts)
                GflpGame.BREAKOUT -> stepBreakout(withPts)
                GflpGame.TETRIS -> stepTetris(withPts)
                GflpGame.DINO -> stepDino(withPts)
                GflpGame.INVADERS -> stepInvaders(withPts)
                GflpGame.SIMON -> stepSimon(withPts)
                GflpGame.DODGE -> stepDodge(withPts)
                GflpGame.WHACK -> stepWhack(withPts)
                GflpGame.FROGGER -> stepFrogger(withPts)
                GflpGame.STACKER -> stepStacker(withPts)
                else -> withPts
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
            if (cur.activeGame != GflpGame.FLAPPY || cur.gameOver) return@update cur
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
                if (rock.id != hit.id) rock
                else if (rock.hp > 1) rock.copy(hp = rock.hp - 1, radius = (rock.radius * 0.86f).coerceAtLeast(0.055f))
                else {
                    gained = 1
                    null
                }
            }
            val nextScore = cur.score + gained
            cur.copy(meteors = nextList, score = nextScore, bestScores = bumpBest(cur.bestScores, GflpGame.METEORS, nextScore))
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
            cur.copy(
                doomX = if (!isWall(nx, cur.doomY)) nx else cur.doomX,
                doomY = if (!isWall(cur.doomX, ny)) ny else cur.doomY,
            )
        }
    }

    fun doomFire() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.DOOM || cur.gameOver) return@update cur
            val target = cur.imps.filter { imp ->
                val dx = imp.x - cur.doomX
                val dy = imp.y - cur.doomY
                val dist = hypot(dx, dy)
                val diff = wrapAngle(atan2(dy, dx) - cur.doomAngle)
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
            cur.copy(doomFlash = 2, imps = remaining, score = nextScore, bestScores = bumpBest(cur.bestScores, GflpGame.DOOM, nextScore))
        }
    }

    fun setPongPaddle(nx: Float) = state.update { it.copy(pongPlayerX = nx.coerceIn(0.14f, 0.86f)) }
    fun setBreakoutPaddle(nx: Float) = state.update { it.copy(brkPaddleX = nx.coerceIn(0.14f, 0.86f)) }
    fun setInvaderShip(nx: Float) = state.update { it.copy(invShipX = nx.coerceIn(0.08f, 0.92f)) }
    fun setDodgeX(nx: Float) = state.update { it.copy(dodgeX = nx.coerceIn(0.08f, 0.92f)) }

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
                val vals = coords.map { next[it] }.filter { it != 0 }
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
                gameOver = !canMove2048(withNew),
                bestScores = bumpBest(cur.bestScores, GflpGame.G2048, nextScore),
            )
        }
    }

    fun toggleMineFlagMode() = state.update { it.copy(mineFlagMode = !it.mineFlagMode) }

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
                return@update cur.copy(mines = next.map { if (it.mine) it.copy(open = true) else it }, gameOver = true)
            }
            floodOpen(next, r, c)
            val openedSafe = next.count { it.open && !it.mine }
            val totalSafe = next.count { !it.mine }
            cur.copy(
                mines = next,
                score = openedSafe,
                gameOver = openedSafe >= totalSafe,
                bestScores = bumpBest(cur.bestScores, GflpGame.MINES, openedSafe),
            )
        }
    }

    fun tetrisMove(dx: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TETRIS || cur.gameOver) return@update cur
            if (tetFits(cur.tetGrid, cur.tetKind, cur.tetRot, cur.tetX + dx, cur.tetY)) cur.copy(tetX = cur.tetX + dx) else cur
        }
    }

    fun tetrisRotate() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TETRIS || cur.gameOver) return@update cur
            val nr = (cur.tetRot + 1) % TET_SHAPES[cur.tetKind].size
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
    }

    fun dinoJump() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.DINO || cur.gameOver) return@update cur
            if (cur.dinoY <= 0.01f) cur.copy(dinoVel = 0.095f) else cur
        }
    }

    fun dropConnect4(col: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.CONNECT4 || cur.gameOver) return@update cur
            val board = cur.c4Board.toMutableList()
            val row = (5 downTo 0).firstOrNull { board[it * 7 + col] == 0 } ?: return@update cur
            board[row * 7 + col] = 1
            if (checkC4Win(board, 1)) {
                val ns = cur.score + 1
                return@update cur.copy(c4Board = board, score = ns, gameOver = true, c4Note = "You win!", bestScores = bumpBest(cur.bestScores, GflpGame.CONNECT4, ns))
            }
            val openCols = (0 until 7).filter { board[it] == 0 }
            if (openCols.isEmpty()) return@update cur.copy(c4Board = board, gameOver = true, c4Note = "Draw")
            val cpuCol = openCols.random()
            val cpuRow = (5 downTo 0).first { board[it * 7 + cpuCol] == 0 }
            board[cpuRow * 7 + cpuCol] = 2
            val cpuWon = checkC4Win(board, 2)
            cur.copy(c4Board = board, gameOver = cpuWon || (0 until 7).none { board[it] == 0 }, c4Note = if (cpuWon) "CPU wins" else "Your turn")
        }
    }

    fun tapTicTacToe(idx: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.TICTACTOE || cur.gameOver) return@update cur
            if (cur.tttBoard[idx] != 0) return@update cur
            val b = cur.tttBoard.toMutableList()
            b[idx] = 1
            if (checkTttWin(b, 1)) {
                val ns = cur.score + 1
                return@update cur.copy(tttBoard = b, score = ns, gameOver = true, tttNote = "You win!", bestScores = bumpBest(cur.bestScores, GflpGame.TICTACTOE, ns))
            }
            val empty = b.indices.filter { b[it] == 0 }
            if (empty.isEmpty()) return@update cur.copy(tttBoard = b, gameOver = true, tttNote = "Draw")
            b[empty.random()] = 2
            val cpuWon = checkTttWin(b, 2)
            cur.copy(tttBoard = b, gameOver = cpuWon || b.none { it == 0 }, tttNote = if (cpuWon) "CPU wins" else "Your turn")
        }
    }

    fun tapSimon(quad: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.SIMON || cur.gameOver || cur.simonShowIdx >= 0) return@update cur
            if (cur.simonSeq[cur.simonInputIdx] != quad) {
                return@update cur.copy(gameOver = true, simonLit = quad)
            }
            val nextIdx = cur.simonInputIdx + 1
            if (nextIdx >= cur.simonSeq.size) {
                val ns = cur.score + 1
                cur.copy(
                    score = ns,
                    simonSeq = cur.simonSeq + Random.nextInt(4),
                    simonShowIdx = 0,
                    simonInputIdx = 0,
                    simonLit = -1,
                    bestScores = bumpBest(cur.bestScores, GflpGame.SIMON, ns),
                )
            } else {
                cur.copy(simonInputIdx = nextIdx, simonLit = quad)
            }
        }
    }

    fun tapMemory(idx: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.MEMORY || cur.gameOver) return@update cur
            if (cur.memMatched[idx] || idx in cur.memOpen) return@update cur
            val open = if (cur.memOpen.size >= 2) listOf(idx) else cur.memOpen + idx
            if (open.size == 2 && cur.memVals[open[0]] == cur.memVals[open[1]]) {
                val m = cur.memMatched.toMutableList()
                m[open[0]] = true
                m[open[1]] = true
                val ns = cur.score + 1
                cur.copy(
                    memMatched = m,
                    memOpen = emptyList(),
                    score = ns,
                    gameOver = m.all { it },
                    bestScores = bumpBest(cur.bestScores, GflpGame.MEMORY, ns),
                )
            } else {
                cur.copy(memOpen = open)
            }
        }
    }

    fun tapLight(r: Int, c: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.LIGHTS || cur.gameOver) return@update cur
            val next = cur.lights.toMutableList()
            for ((dr, dc) in listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val nr = r + dr
                val nc = c + dc
                if (nr in 0 until 5 && nc in 0 until 5) next[nr * 5 + nc] = !next[nr * 5 + nc]
            }
            val ns = cur.score + 1
            val won = next.none { it }
            cur.copy(
                lights = next,
                score = ns,
                gameOver = won,
                bestScores = if (won) bumpBest(cur.bestScores, GflpGame.LIGHTS, (50 - ns).coerceAtLeast(1)) else cur.bestScores,
            )
        }
    }

    fun tapWhack(idx: Int) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.WHACK || cur.gameOver) return@update cur
            if (idx == cur.moleIdx) {
                val ns = cur.score + 1
                cur.copy(
                    score = ns,
                    moleIdx = Random.nextInt(9),
                    moleTtl = (10 - ns / 5).coerceAtLeast(4),
                    bestScores = bumpBest(cur.bestScores, GflpGame.WHACK, ns),
                )
            } else cur
        }
    }

    fun moveFrog(dir: SnakeDir) {
        state.update { cur ->
            if (cur.activeGame != GflpGame.FROGGER || cur.gameOver) return@update cur
            val nx = (cur.frogX + dir.dx).coerceIn(0, 6)
            val ny = (cur.frogY + dir.dy).coerceIn(0, 6)
            if (ny == 0) {
                val ns = cur.score + 1
                cur.copy(frogX = 3, frogY = 6, score = ns, bestScores = bumpBest(cur.bestScores, GflpGame.FROGGER, ns))
            } else {
                cur.copy(frogX = nx, frogY = ny)
            }
        }
    }

    fun tapStacker() {
        state.update { cur ->
            if (cur.activeGame != GflpGame.STACKER || cur.gameOver) return@update cur
            val prev = cur.stackRows.last()
            val left = maxOf(prev.first, cur.stackCurX)
            val right = minOf(prev.first + prev.second, cur.stackCurX + cur.stackCurW)
            val overlap = right - left
            if (overlap <= 0.03f) return@update cur.copy(gameOver = true)
            val ns = cur.score + 1
            val rows = (cur.stackRows + (left to overlap)).takeLast(14)
            cur.copy(
                stackRows = rows,
                stackCurX = 0.02f,
                stackCurW = overlap,
                stackDir = (abs(cur.stackDir) + 0.002f).coerceAtMost(0.06f),
                score = ns,
                bestScores = bumpBest(cur.bestScores, GflpGame.STACKER, ns),
            )
        }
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
        if (next.x !in 0 until SNAKE_COLS || next.y !in 0 until SNAKE_ROWS || next in body) return cur.copy(gameOver = true)
        val nextSnake = if (ate) listOf(next) + cur.snake else listOf(next) + cur.snake.dropLast(1)
        val ns = if (ate) cur.score + 1 else cur.score
        return cur.copy(snake = nextSnake, food = if (ate) spawnFood(nextSnake) else cur.food, score = ns, bestScores = bumpBest(cur.bestScores, GflpGame.SNAKE, ns))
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
        val hit = pipes.any { p -> BIRD_X + 0.025f > p.x && BIRD_X - 0.025f < p.x + PIPE_W && abs(by - p.gapCenterY) > GAP_HALF - 0.025f }
        return cur.copy(birdY = by, birdVel = vel, pipes = pipes, score = score, gameOver = hit, bestScores = bumpBest(cur.bestScores, GflpGame.FLAPPY, score))
    }

    private fun stepMeteors(cur: GflpUiState): GflpUiState {
        var hp = cur.earthHp
        val speed = (0.018f + cur.score * 0.0007f).coerceAtMost(0.042f)
        val kept = cur.meteors.mapNotNull { rock ->
            val ny = rock.y + speed
            if (ny >= 0.92f) {
                hp -= 1
                null
            } else rock.copy(y = ny)
        }.toMutableList()
        var nid = cur.nextMeteorId
        val tick = cur.meteorTick + 1
        val every = (12 - cur.score / 8).coerceAtLeast(6)
        if (tick >= every) {
            kept.add(MeteorRock(nid++, 0.14f + Random.nextFloat() * 0.72f, 0.06f, 0.075f + Random.nextFloat() * 0.025f, if (Random.nextBoolean()) 2 else 1))
        }
        return cur.copy(meteors = kept, earthHp = hp.coerceAtLeast(0), meteorTick = if (tick >= every) 0 else tick, nextMeteorId = nid, gameOver = hp <= 0)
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
                imp.copy(x = if (!isWall(nx, imp.y)) nx else imp.x, y = if (!isWall(imp.x, ny)) ny else imp.y)
            }
        }
        return cur.copy(imps = moved, doomHp = hp.coerceAtLeast(0), doomFlash = (cur.doomFlash - 1).coerceAtLeast(0), gameOver = hp <= 0)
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
        if (by <= 0.11f && abs(bx - cpu) < 0.15f && vy < 0f) vy = abs(vy)
        else if (by <= 0.03f) {
            vy = abs(vy)
            score += 1
        }
        if (by >= 0.89f && abs(bx - cur.pongPlayerX) < 0.16f && vy > 0f) {
            vy = -abs(vy)
            vx += (bx - cur.pongPlayerX) * 0.06f
            score += 1
        }
        return cur.copy(pongCpuX = cpu, pongBallX = bx, pongBallY = by, pongVx = vx.coerceIn(-0.045f, 0.045f), pongVy = vy, score = score, gameOver = by > 0.97f, bestScores = bumpBest(cur.bestScores, GflpGame.PONG, score))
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
                } else b
            }
        }
        val nextBricks = if (bricks.none { it.alive }) bricks.map { it.copy(alive = true) } else bricks
        return cur.copy(brkBallX = bx, brkBallY = by, brkVx = vx, brkVy = vy, bricks = nextBricks, score = score, gameOver = by > 0.97f, bestScores = bumpBest(cur.bestScores, GflpGame.BREAKOUT, score))
    }

    private fun stepTetris(cur: GflpUiState): GflpUiState =
        if (tetFits(cur.tetGrid, cur.tetKind, cur.tetRot, cur.tetX, cur.tetY + 1)) cur.copy(tetY = cur.tetY + 1) else lockTetris(cur)

    private fun lockTetris(cur: GflpUiState): GflpUiState {
        val grid = cur.tetGrid.toMutableList()
        currentTetCells(cur).forEach { (x, y) -> if (x in 0 until TET_W && y in 0 until TET_H) grid[y * TET_W + x] = 1 }
        val keptRows = (0 until TET_H).map { r -> grid.subList(r * TET_W, (r + 1) * TET_W).toList() }.filter { row -> row.any { it == 0 } }
        val cleared = TET_H - keptRows.size
        val rebuilt = List(cleared * TET_W) { 0 } + keptRows.flatten()
        val nk = Random.nextInt(TET_SHAPES.size)
        val over = !tetFits(rebuilt, nk, 0, 3, 0)
        val ns = cur.score + cleared * 10 + 1
        return cur.copy(tetGrid = rebuilt, tetKind = nk, tetRot = 0, tetX = 3, tetY = 0, score = ns, gameOver = over, bestScores = bumpBest(cur.bestScores, GflpGame.TETRIS, ns))
    }

    private fun stepDino(cur: GflpUiState): GflpUiState {
        val nv = cur.dinoVel - 0.012f
        val ny = (cur.dinoY + nv).coerceAtLeast(0f)
        val speed = (0.032f + cur.score * 0.0005f).coerceAtMost(0.06f)
        var score = cur.score
        val moved = cur.cacti.mapNotNull { cx ->
            val nx = cx - speed
            if (nx < -0.05f) {
                score += 1
                null
            } else nx
        }.toMutableList()
        val far = moved.maxOrNull() ?: 0f
        if (far < 0.55f && Random.nextInt(10) < 3) moved.add(1.08f)
        val hit = moved.any { cx -> abs(cx - 0.2f) < 0.055f && ny < 0.14f }
        return cur.copy(dinoY = ny, dinoVel = if (ny == 0f) 0f else nv, cacti = moved, score = score, gameOver = hit, bestScores = bumpBest(cur.bestScores, GflpGame.DINO, score))
    }

    private fun stepInvaders(cur: GflpUiState): GflpUiState {
        val bullets = cur.invBullets.mapNotNull { b -> if (b.y - 0.06f < 0f) null else b.copy(y = b.y - 0.06f) }.toMutableList()
        val ft = cur.invFireTick + 1
        if (ft >= 5) bullets.add(Bullet(cur.invShipX, 0.84f))
        var dir = cur.invDir
        val aliveAliens = cur.invAliens.filter { it.alive }
        val hitEdge = aliveAliens.any { it.x + dir > 0.94f || it.x + dir < 0.06f }
        var score = cur.score
        val nextAliens = cur.invAliens.map { a ->
            if (!a.alive) a
            else {
                val nx = if (hitEdge) a.x else a.x + dir
                val ny = if (hitEdge) a.y + 0.045f else a.y
                val hitB = bullets.indexOfFirst { hypot(it.x - nx, it.y - ny) < 0.06f }
                if (hitB >= 0) {
                    bullets.removeAt(hitB)
                    score += 1
                    a.copy(x = nx, y = ny, alive = false)
                } else a.copy(x = nx, y = ny)
            }
        }
        if (hitEdge) dir = -dir
        val respawn = if (nextAliens.none { it.alive }) {
            buildList { for (r in 0 until 3) for (c in 0 until 6) add(Alien(0.14f + c * 0.14f, 0.12f + r * 0.1f, true)) }
        } else nextAliens
        val lost = respawn.any { it.alive && it.y >= 0.82f }
        return cur.copy(invAliens = respawn, invDir = dir, invBullets = bullets, invFireTick = if (ft >= 5) 0 else ft, score = score, gameOver = lost, bestScores = bumpBest(cur.bestScores, GflpGame.INVADERS, score))
    }

    private fun stepSimon(cur: GflpUiState): GflpUiState {
        if (cur.simonShowIdx < 0) return cur.copy(simonLit = -1)
        return if (cur.simonLit >= 0) {
            val nextIdx = cur.simonShowIdx + 1
            if (nextIdx >= cur.simonSeq.size) cur.copy(simonShowIdx = -1, simonLit = -1)
            else cur.copy(simonShowIdx = nextIdx, simonLit = -1)
        } else {
            cur.copy(simonLit = cur.simonSeq[cur.simonShowIdx])
        }
    }

    private fun stepDodge(cur: GflpUiState): GflpUiState {
        var score = cur.score
        val speed = (0.032f + score * 0.0005f).coerceAtMost(0.065f)
        val kept = cur.dodgeBlocks.mapNotNull { b ->
            val ny = b.y + speed
            if (ny > 1.02f) {
                score += 1
                null
            } else b.copy(y = ny)
        }.toMutableList()
        val t = cur.dodgeTick + 1
        if (t >= 8) kept.add(FallingBlock(Random.nextFloat() * 0.82f, 0f, 0.16f))
        val hit = kept.any { b -> b.y in 0.82f..0.94f && cur.dodgeX in (b.x - 0.04f)..(b.x + b.w + 0.04f) }
        return cur.copy(dodgeBlocks = kept, dodgeTick = if (t >= 8) 0 else t, score = score, gameOver = hit, bestScores = bumpBest(cur.bestScores, GflpGame.DODGE, score))
    }

    private fun stepWhack(cur: GflpUiState): GflpUiState {
        val ttl = cur.moleTtl - 1
        return if (ttl <= 0) {
            val misses = cur.moleMisses + 1
            cur.copy(moleIdx = Random.nextInt(9), moleTtl = (10 - cur.score / 5).coerceAtLeast(4), moleMisses = misses, gameOver = misses >= 5)
        } else cur.copy(moleTtl = ttl)
    }

    private fun stepFrogger(cur: GflpUiState): GflpUiState {
        val cars = cur.frogCars.map { c ->
            var nx = c.x + c.speed
            if (nx > 1.15f) nx = -0.15f
            if (nx < -0.15f) nx = 1.15f
            c.copy(x = nx)
        }
        val fx = (cur.frogX + 0.5f) / 7f
        val hit = cars.any { c -> c.row == cur.frogY && abs(c.x - fx) < 0.1f }
        return cur.copy(frogCars = cars, gameOver = hit)
    }

    private fun stepStacker(cur: GflpUiState): GflpUiState {
        var nx = cur.stackCurX + cur.stackDir
        var dir = cur.stackDir
        if (nx <= 0f) {
            nx = 0f
            dir = abs(dir)
        } else if (nx + cur.stackCurW >= 1f) {
            nx = 1f - cur.stackCurW
            dir = -abs(dir)
        }
        return cur.copy(stackCurX = nx, stackDir = dir)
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

    private fun spawnImps(): List<ImpEnemy> = listOf(ImpEnemy(1, 4.5f, 2.5f, 2), ImpEnemy(2, 7.5f, 4.5f, 2), ImpEnemy(3, 3.5f, 7.5f, 3))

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
        if (cell.adj == 0) for (dr in -1..1) for (dc in -1..1) if (dr != 0 || dc != 0) floodOpen(list, r + dr, c + dc)
    }

    private fun freshLights(): List<Boolean> {
        val grid = MutableList(25) { false }
        repeat(8) {
            val r = Random.nextInt(5)
            val c = Random.nextInt(5)
            for ((dr, dc) in listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val nr = r + dr
                val nc = c + dc
                if (nr in 0 until 5 && nc in 0 until 5) grid[nr * 5 + nc] = !grid[nr * 5 + nc]
            }
        }
        return grid
    }

    private fun checkC4Win(b: List<Int>, p: Int): Boolean {
        for (r in 0 until 6) for (c in 0 until 7) {
            if (b[r * 7 + c] != p) continue
            if (c <= 3 && (1..3).all { b[r * 7 + c + it] == p }) return true
            if (r <= 2 && (1..3).all { b[(r + it) * 7 + c] == p }) return true
            if (r <= 2 && c <= 3 && (1..3).all { b[(r + it) * 7 + c + it] == p }) return true
            if (r >= 3 && c <= 3 && (1..3).all { b[(r - it) * 7 + c + it] == p }) return true
        }
        return false
    }

    private fun checkTttWin(b: List<Int>, p: Int): Boolean {
        val lines = listOf(
            listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
            listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
            listOf(0, 4, 8), listOf(2, 4, 6),
        )
        return lines.any { l -> l.all { b[it] == p } }
    }

    private fun randomGap(): Float = 0.28f + Random.nextFloat() * 0.44f
    private fun bumpBest(map: Map<GflpGame, Int>, g: GflpGame, score: Int): Map<GflpGame, Int> =
        if (score > (map[g] ?: 0)) map + (g to score) else map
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
    val angle = atan2(y1 - y0, x1 - x0)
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

        LaunchedEffect(ui.hubTab) {
            if (ui.hubTab != HubTab.STOCKS) return@LaunchedEffect
            while (true) {
                delay(4000L)
                viewModel.tickMarket()
            }
        }

        LaunchedEffect(ui.raceRunning) {
            if (!ui.raceRunning) return@LaunchedEffect
            while (true) {
                delay(120L)
                viewModel.stepRace()
            }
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
                if (active != null) {
                    GameShell(active, ui, viewModel)
                } else {
                    HomeHub(ui, viewModel)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.HomeHub(ui: GflpUiState, vm: HomeScreenViewModel) {
    val ink = inkColor()
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(text = "GFLP", variant = LightTextVariant.Heading)
        LightIcon(icon = LightIcons.SETTINGS, modifier = Modifier.lightClickable { LightThemeController.toggle() })
    }
    LightText(
        text = "PP " + ui.playPoints.toInt() + "  |  1 PP/sec in games",
        variant = LightTextVariant.Detail,
        lighten = true,
        modifier = Modifier.padding(bottom = 10.dp),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HubTab.entries.forEach { tab ->
            val selected = ui.hubTab == tab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .border(if (selected) 2.dp else 1.dp, ink)
                    .lightClickable { vm.setHubTab(tab) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                LightText(text = tab.label, variant = LightTextVariant.Detail, lighten = !selected)
            }
        }
    }
    when (ui.hubTab) {
        HubTab.NONE -> LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(GflpGame.entries) { game ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ink)
                        .lightClickable { vm.openGame(game) }
                        .padding(14.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LightText(text = game.title, variant = LightTextVariant.Copy)
                        LightText(text = "Best " + ui.bestFor(game), variant = LightTextVariant.Detail, lighten = true)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    LightText(text = game.tagline, variant = LightTextVariant.Detail, lighten = true)
                }
            }
        }
        HubTab.STOCKS -> StocksView(ui, vm, ink)
        HubTab.CASINO -> CasinoView(ui, vm, ink)
        HubTab.RACES -> RacesView(ui, vm, ink)
    }
}

@Composable
private fun ColumnScope.StocksView(ui: GflpUiState, vm: HomeScreenViewModel, ink: Color) {
    LightText(text = "Prices update every 4s. Buy low, sell high.", variant = LightTextVariant.Detail, lighten = true, modifier = Modifier.padding(bottom = 10.dp))
    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(ui.stocks) { s ->
            val sign = if (s.delta >= 0) "+" else ""
            Column(modifier = Modifier.fillMaxWidth().border(1.dp, ink).padding(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LightText(text = s.ticker + "  (" + s.price + " PP)", variant = LightTextVariant.Copy)
                    LightText(text = sign + s.delta + " | Own " + s.shares, variant = LightTextVariant.Detail, lighten = true)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionKey("Buy 1", Modifier.weight(1f)) { vm.buyStock(s.ticker) }
                    ActionKey("Sell 1", Modifier.weight(1f)) { vm.sellStock(s.ticker) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CasinoView(ui: GflpUiState, vm: HomeScreenViewModel, ink: Color) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionKey("-5", Modifier.weight(1f)) { vm.adjustBjBet(-5) }
            Box(modifier = Modifier.weight(2f), contentAlignment = Alignment.Center) {
                LightText(text = "Bet: " + ui.bjBet + " PP", variant = LightTextVariant.Copy)
            }
            ActionKey("+5", Modifier.weight(1f)) { vm.adjustBjBet(5) }
        }
        Column(modifier = Modifier.fillMaxWidth().border(1.dp, ink).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LightText(text = "Blackjack", variant = LightTextVariant.Copy)
            val dStr = if (ui.bjActive && ui.bjDealer.isNotEmpty()) ui.bjDealer.first().toString() + ", ?" else ui.bjDealer.joinToString(", ")
            LightText(text = "Dealer: " + dStr, variant = LightTextVariant.Detail, lighten = true)
            LightText(text = "You: " + ui.bjPlayer.joinToString(", "), variant = LightTextVariant.Detail)
            LightText(text = ui.bjNote, variant = LightTextVariant.Detail, lighten = true)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ui.bjActive) {
                    ActionKey("Deal", Modifier.weight(1f), vm::bjDeal)
                } else {
                    ActionKey("Hit", Modifier.weight(1f), vm::bjHit)
                    ActionKey("Stand", Modifier.weight(1f), vm::bjStand)
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth().border(1.dp, ink).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LightText(text = "High Roll Dice", variant = LightTextVariant.Copy)
            LightText(text = ui.diceNote, variant = LightTextVariant.Detail, lighten = true)
            ActionKey("Roll (" + ui.bjBet + " PP)", Modifier.fillMaxWidth(), vm::rollDice)
        }
    }
}

@Composable
private fun ColumnScope.RacesView(ui: GflpUiState, vm: HomeScreenViewModel, ink: Color) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionKey("-5", Modifier.weight(1f)) { vm.adjustRaceBet(-5) }
            Box(modifier = Modifier.weight(2f), contentAlignment = Alignment.Center) {
                LightText(text = "Bet: " + ui.raceBet + " PP", variant = LightTextVariant.Copy)
            }
            ActionKey("+5", Modifier.weight(1f)) { vm.adjustRaceBet(5) }
        }
        Column(modifier = Modifier.fillMaxWidth().border(1.dp, ink).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeScreenViewModel.RACERS.forEachIndexed { idx, name ->
                val picked = ui.racePick == idx
                Column(modifier = Modifier.fillMaxWidth().lightClickable { vm.pickRacer(idx) }) {
                    LightText(text = (if (picked) "> " else "") + name, variant = LightTextVariant.Detail, lighten = !picked)
                    Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                        drawLine(ink.copy(alpha = 0.25f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 2f)
                        drawRect(ink, Offset(ui.racePos[idx] * (size.width - 16f), 1f), Size(16f, size.height - 2f))
                    }
                }
            }
        }
        LightText(text = ui.raceNote, variant = LightTextVariant.Detail, lighten = true)
        ActionKey(if (ui.raceRunning) "Racing..." else "Start Race", Modifier.fillMaxWidth(), vm::startRace)
    }
}

@Composable
private fun ColumnScope.GameShell(game: GflpGame, ui: GflpUiState, vm: HomeScreenViewModel) {
    val ink = inkColor()
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(text = "< Menu", variant = LightTextVariant.Detail, modifier = Modifier.lightClickable { vm.returnToCatalog() })
        LightText(text = game.title, variant = LightTextVariant.Copy)
        LightText(text = ui.score.toString() + " | PP " + ui.playPoints.toInt(), variant = LightTextVariant.Detail, lighten = true)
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
                        GflpGame.MINES -> vm.tapMine((ny * 7).toInt().coerceIn(0, 6), (nx * 7).toInt().coerceIn(0, 6))
                        GflpGame.DINO -> vm.dinoJump()
                        GflpGame.CONNECT4 -> vm.dropConnect4((nx * 7).toInt().coerceIn(0, 6))
                        GflpGame.TICTACTOE -> vm.tapTicTacToe((ny * 3).toInt().coerceIn(0, 2) * 3 + (nx * 3).toInt().coerceIn(0, 2))
                        GflpGame.SIMON -> vm.tapSimon((if (ny >= 0.5f) 2 else 0) + (if (nx >= 0.5f) 1 else 0))
                        GflpGame.MEMORY -> vm.tapMemory((ny * 4).toInt().coerceIn(0, 3) * 4 + (nx * 4).toInt().coerceIn(0, 3))
                        GflpGame.LIGHTS -> vm.tapLight((ny * 5).toInt().coerceIn(0, 4), (nx * 5).toInt().coerceIn(0, 4))
                        GflpGame.WHACK -> vm.tapWhack((ny * 3).toInt().coerceIn(0, 2) * 3 + (nx * 3).toInt().coerceIn(0, 2))
                        GflpGame.STACKER -> vm.tapStacker()
                        else -> Unit
                    }
                }
            }
            .pointerInput(game) {
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDrag = { change, amount ->
                        dx += amount.x
                        dy += amount.y
                        val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                        when (game) {
                            GflpGame.PONG -> vm.setPongPaddle(nx)
                            GflpGame.BREAKOUT -> vm.setBreakoutPaddle(nx)
                            GflpGame.INVADERS -> vm.setInvaderShip(nx)
                            GflpGame.DODGE -> vm.setDodgeX(nx)
                            else -> Unit
                        }
                    },
                    onDragEnd = {
                        if (abs(dx) < 28f && abs(dy) < 28f) return@detectDragGestures
                        val dir = if (abs(dx) > abs(dy)) {
                            if (dx > 0) SnakeDir.RIGHT else SnakeDir.LEFT
                        } else {
                            if (dy > 0) SnakeDir.DOWN else SnakeDir.UP
                        }
                        when (game) {
                            GflpGame.SNAKE -> vm.turnSnake(dir)
                            GflpGame.G2048 -> vm.swipe2048(dir)
                            GflpGame.FROGGER -> vm.moveFrog(dir)
                            else -> Unit
                        }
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
            GflpGame.DINO -> DinoBoard(ui, ink)
            GflpGame.INVADERS -> InvadersBoard(ui, ink)
            GflpGame.CONNECT4 -> Connect4Board(ui, ink)
            GflpGame.TICTACTOE -> TicTacToeBoard(ui, ink)
            GflpGame.SIMON -> SimonBoard(ui, ink)
            GflpGame.MEMORY -> MemoryBoard(ui, ink)
            GflpGame.LIGHTS -> LightsBoard(ui, ink)
            GflpGame.DODGE -> DodgeBoard(ui, ink)
            GflpGame.WHACK -> WhackBoard(ui, ink)
            GflpGame.FROGGER -> FroggerBoard(ui, ink)
            GflpGame.STACKER -> StackerBoard(ui, ink)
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
        GflpGame.SNAKE -> LightText(text = "Swipe anywhere to turn", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.FLAPPY -> ActionKey("Flap", Modifier.fillMaxWidth(), vm::flapBird)
        GflpGame.METEORS -> LightText(text = "Earth HP " + ui.earthHp + "/5 | Tap meteors", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.DOOM -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionKey("Turn L", Modifier.weight(1f)) { vm.doomTurn(-0.24f) }
                ActionKey("Step", Modifier.weight(1f)) { vm.doomMove(0.35f) }
                ActionKey("Turn R", Modifier.weight(1f)) { vm.doomTurn(0.24f) }
            }
            ActionKey("FIRE (HP " + ui.doomHp + ")", Modifier.fillMaxWidth(), vm::doomFire)
        }
        GflpGame.PONG, GflpGame.BREAKOUT, GflpGame.INVADERS, GflpGame.DODGE -> LightText(text = "Drag across board to steer", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.G2048 -> LightText(text = "Swipe board to merge tiles", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.MINES -> ActionKey(if (ui.mineFlagMode) "Mode: FLAG" else "Mode: DIG", Modifier.fillMaxWidth(), vm::toggleMineFlagMode)
        GflpGame.TETRIS -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionKey("Left", Modifier.weight(1f)) { vm.tetrisMove(-1) }
            ActionKey("Rot", Modifier.weight(1f), vm::tetrisRotate)
            ActionKey("Drop", Modifier.weight(1f), vm::tetrisDrop)
            ActionKey("Right", Modifier.weight(1f)) { vm.tetrisMove(1) }
        }
        GflpGame.DINO -> ActionKey("Jump", Modifier.fillMaxWidth(), vm::dinoJump)
        GflpGame.CONNECT4 -> LightText(text = ui.c4Note, variant = LightTextVariant.Detail, lighten = true)
        GflpGame.TICTACTOE -> LightText(text = ui.tttNote, variant = LightTextVariant.Detail, lighten = true)
        GflpGame.SIMON -> LightText(text = if (ui.simonShowIdx >= 0) "Watch..." else "Repeat sequence", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.MEMORY -> LightText(text = "Tap two tiles to match pairs", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.LIGHTS -> LightText(text = "Turn every tile off", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.WHACK -> LightText(text = "Misses: " + ui.moleMisses + "/5", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.FROGGER -> LightText(text = "Swipe to hop across traffic", variant = LightTextVariant.Detail, lighten = true)
        GflpGame.STACKER -> ActionKey("Drop Block", Modifier.fillMaxWidth(), vm::tapStacker)
    }
}

@Composable
private fun ActionKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    val ink = inkColor()
    Box(
        modifier = modifier.border(1.dp, ink).lightClickable { onClick() }.padding(horizontal = 12.dp, vertical = 11.dp),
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
        drawCircle(ink, minOf(cw, ch) * 0.34f, Offset((ui.food.x + 0.5f) * cw, (ui.food.y + 0.5f) * ch), style = Stroke(2.dp.toPx()))
        ui.snake.forEachIndexed { idx, cell ->
            val pad = 2.dp.toPx()
            drawRect(ink, Offset(cell.x * cw + pad, cell.y * ch + pad), Size((cw - pad * 2).coerceAtLeast(2f), (ch - pad * 2).coerceAtLeast(2f)), style = if (idx == 0) Stroke(3.dp.toPx()) else Fill)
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
            val r = rock.radius * minOf(size.width, size.height)
            drawCircle(ink, r, Offset(rock.x * size.width, rock.y * size.height), style = if (rock.hp > 1) Fill else Stroke(2.5.dp.toPx()))
        }
    }
}

@Composable
private fun DoomViewport(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val rays = 36
        val fov = 1.05f
        val colW = size.width / rays
        drawLine(ink.copy(alpha = 0.25f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1f)
        for (i in 0 until rays) {
            val rayAngle = ui.doomAngle - fov / 2f + (i.toFloat() / rays) * fov
            val dist = (castRay(ui.doomX, ui.doomY, rayAngle) * cos(rayAngle - ui.doomAngle)).coerceAtLeast(0.25f)
            val wallH = (size.height / dist).coerceAtMost(size.height)
            drawRect(ink.copy(alpha = (1f - dist / 8f).coerceIn(0.18f, 0.9f)), Offset(i * colW, (size.height - wallH) / 2f), Size(colW + 0.5f, wallH))
        }
        ui.imps.forEach { imp ->
            val dx = imp.x - ui.doomX
            val dy = imp.y - ui.doomY
            val dist = hypot(dx, dy).coerceAtLeast(0.3f)
            val diff = wrapAngle(atan2(dy, dx) - ui.doomAngle)
            if (abs(diff) < fov * 0.6f && hasLineOfSight(ui.doomX, ui.doomY, imp.x, imp.y)) {
                val sx = (0.5f + diff / fov) * size.width
                val h = (size.height * 0.55f / dist).coerceIn(14f, size.height * 0.7f)
                val w = h * 0.65f
                drawRect(ink, Offset(sx - w / 2f, size.height / 2f - h / 2f), Size(w, h), style = Stroke(3.dp.toPx()))
            }
        }
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawLine(ink, Offset(cx - 8.dp.toPx(), cy), Offset(cx + 8.dp.toPx(), cy), 2.dp.toPx())
        drawLine(ink, Offset(cx, cy - 8.dp.toPx()), Offset(cx, cy + 8.dp.toPx()), 2.dp.toPx())
        if (ui.doomFlash > 0) drawLine(ink, Offset(cx, size.height), Offset(cx, cy), 4.dp.toPx())
    }
}

@Composable
private fun PongBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val pw = size.width * 0.24f
        drawRect(ink, Offset(ui.pongCpuX * size.width - pw / 2f, size.height * 0.08f), Size(pw, 8.dp.toPx()))
        drawRect(ink, Offset(ui.pongPlayerX * size.width - pw / 2f, size.height * 0.90f), Size(pw, 8.dp.toPx()))
        drawCircle(ink, 6.dp.toPx(), Offset(ui.pongBallX * size.width, ui.pongBallY * size.height))
    }
}

@Composable
private fun BreakoutBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        ui.bricks.filter { it.alive }.forEach { b ->
            drawRect(ink, Offset((0.05f + b.col * 0.15f) * size.width, (0.08f + b.row * 0.075f) * size.height), Size(0.135f * size.width, 0.055f * size.height), style = Stroke(2.dp.toPx()))
        }
        val pw = size.width * 0.24f
        drawRect(ink, Offset(ui.brkPaddleX * size.width - pw / 2f, size.height * 0.90f), Size(pw, 8.dp.toPx()))
        drawCircle(ink, 6.dp.toPx(), Offset(ui.brkBallX * size.width, ui.brkBallY * size.height))
    }
}

@Composable
private fun Grid2048Board(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until 4) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 4) {
                    val v = ui.board2048[r * 4 + c]
                    Box(modifier = Modifier.weight(1f).fillMaxSize().border(1.dp, ink), contentAlignment = Alignment.Center) {
                        if (v > 0) LightText(text = v.toString(), variant = LightTextVariant.Copy)
                    }
                }
            }
        }
    }
}

@Composable
private fun MinesBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (r in 0 until 7) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 7) {
                    val cell = ui.mines.getOrNull(r * 7 + c)
                    val label = when {
                        cell == null -> ""
                        cell.open && cell.mine -> "*"
                        cell.open && cell.adj > 0 -> cell.adj.toString()
                        cell.open -> "."
                        cell.flag -> "F"
                        else -> ""
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxSize().border(1.dp, ink.copy(alpha = if (cell?.open == true) 0.35f else 1f)), contentAlignment = Alignment.Center) {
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
        for (y in 0 until HomeScreenViewModel.TET_H) for (x in 0 until HomeScreenViewModel.TET_W) {
            if (ui.tetGrid[y * HomeScreenViewModel.TET_W + x] != 0) drawRect(ink, Offset(x * cw + 1f, y * ch + 1f), Size(cw - 2f, ch - 2f))
        }
        activeCells.forEach { (x, y) ->
            if (x in 0 until HomeScreenViewModel.TET_W && y in 0 until HomeScreenViewModel.TET_H) {
                drawRect(ink, Offset(x * cw + 1f, y * ch + 1f), Size(cw - 2f, ch - 2f), style = Stroke(2.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun DinoBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val groundY = size.height * 0.82f
        drawLine(ink, Offset(0f, groundY), Offset(size.width, groundY), 2.dp.toPx())
        val dinoH = 22.dp.toPx()
        drawRect(ink, Offset(size.width * 0.2f - 8.dp.toPx(), groundY - dinoH - ui.dinoY * size.height * 0.5f), Size(16.dp.toPx(), dinoH))
        ui.cacti.forEach { cx ->
            drawRect(ink, Offset(cx * size.width - 5.dp.toPx(), groundY - 20.dp.toPx()), Size(10.dp.toPx(), 20.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun InvadersBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        ui.invAliens.filter { it.alive }.forEach { a ->
            drawRect(ink, Offset(a.x * size.width - 8.dp.toPx(), a.y * size.height - 6.dp.toPx()), Size(16.dp.toPx(), 12.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
        ui.invBullets.forEach { b ->
            drawRect(ink, Offset(b.x * size.width - 2f, b.y * size.height - 6f), Size(4f, 12f))
        }
        drawRect(ink, Offset(ui.invShipX * size.width - 14.dp.toPx(), size.height * 0.88f), Size(28.dp.toPx(), 10.dp.toPx()))
    }
}

@Composable
private fun Connect4Board(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cw = size.width / 7f
        val ch = size.height / 6f
        val r = minOf(cw, ch) * 0.36f
        for (row in 0 until 6) for (col in 0 until 7) {
            val v = ui.c4Board[row * 7 + col]
            val c = Offset((col + 0.5f) * cw, (row + 0.5f) * ch)
            when (v) {
                1 -> drawCircle(ink, r, c, style = Fill)
                2 -> drawCircle(ink, r, c, style = Stroke(3.dp.toPx()))
                else -> drawCircle(ink.copy(alpha = 0.2f), r * 0.6f, c, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

@Composable
private fun TicTacToeBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until 3) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 3) {
                    val v = ui.tttBoard[r * 3 + c]
                    Box(modifier = Modifier.weight(1f).fillMaxSize().border(1.dp, ink), contentAlignment = Alignment.Center) {
                        val txt = when (v) { 1 -> "X"; 2 -> "O"; else -> "" }
                        if (txt.isNotEmpty()) LightText(text = txt, variant = LightTextVariant.Heading)
                    }
                }
            }
        }
    }
}

@Composable
private fun SimonBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (r in 0 until 2) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (c in 0 until 2) {
                    val idx = r * 2 + c
                    val lit = ui.simonLit == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .border(2.dp, ink)
                            .background(if (lit) ink else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        LightText(text = (idx + 1).toString(), variant = LightTextVariant.Heading)
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until 4) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 4) {
                    val idx = r * 4 + c
                    val show = ui.memMatched[idx] || idx in ui.memOpen
                    Box(modifier = Modifier.weight(1f).fillMaxSize().border(1.dp, ink), contentAlignment = Alignment.Center) {
                        if (show) LightText(text = ui.memVals.getOrNull(idx)?.toString() ?: "", variant = LightTextVariant.Copy)
                    }
                }
            }
        }
    }
}

@Composable
private fun LightsBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until 5) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 5) {
                    val on = ui.lights[r * 5 + c]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .border(1.dp, ink)
                            .background(if (on) ink else Color.Transparent),
                    )
                }
            }
        }
    }
}

@Composable
private fun DodgeBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        ui.dodgeBlocks.forEach { b ->
            drawRect(ink, Offset(b.x * size.width, b.y * size.height), Size(b.w * size.width, 14.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
        drawCircle(ink, 8.dp.toPx(), Offset(ui.dodgeX * size.width, size.height * 0.88f))
    }
}

@Composable
private fun WhackBoard(ui: GflpUiState, ink: Color) {
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in 0 until 3) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0 until 3) {
                    val active = ui.moleIdx == r * 3 + c
                    Box(
                        modifier = Modifier.weight(1f).fillMaxSize().border(1.dp, ink).background(if (active) ink else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) LightText(text = "O", variant = LightTextVariant.Heading)
                    }
                }
            }
        }
    }
}

@Composable
private fun FroggerBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cw = size.width / 7f
        val ch = size.height / 7f
        for (r in 1..5) drawLine(ink.copy(alpha = 0.15f), Offset(0f, r * ch), Offset(size.width, r * ch), 1f)
        ui.frogCars.forEach { c ->
            drawRect(ink, Offset(c.x * size.width - cw * 0.45f, c.row * ch + ch * 0.2f), Size(cw * 0.9f, ch * 0.6f), style = Stroke(2.dp.toPx()))
        }
        drawCircle(ink, minOf(cw, ch) * 0.32f, Offset((ui.frogX + 0.5f) * cw, (ui.frogY + 0.5f) * ch))
    }
}

@Composable
private fun StackerBoard(ui: GflpUiState, ink: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val rowH = size.height / 16f
        ui.stackRows.forEachIndexed { i, (x, w) ->
            val y = size.height - (i + 1) * rowH
            drawRect(ink, Offset(x * size.width, y + 1f), Size(w * size.width, rowH - 2f))
        }
        val curY = size.height - (ui.stackRows.size + 1) * rowH
        drawRect(ink, Offset(ui.stackCurX * size.width, curY + 1f), Size(ui.stackCurW * size.width, rowH - 2f), style = Stroke(2.5.dp.toPx()))
    }
}
