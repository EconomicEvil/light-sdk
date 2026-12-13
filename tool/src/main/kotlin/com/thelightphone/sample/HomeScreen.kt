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
    // Fake Stocks
    val stocks: List<StockInfo> = listOf(
        StockInfo("INK", 12, 0),
        StockInfo("BYTE", 25, 0),
        StockInfo("VOLT", 48, 0),
    ),
    // Fake Casino (Blackjack + Dice)
    val bjBet: Int = 10,
    val bjActive: Boolean = false,
    val bjPlayer: List<Int> = emptyList(),
    val bjDealer: List<Int> = emptyList(),
    val bjNote: String = "Place a bet and deal",
    val diceNote: String = "Roll 4-6 to double your bet",
    // Fake Races
    val raceBet: Int = 10,
    val racePick: Int = 0,
    val raceRunning: Boolean = false,
    val racePos: List<Float> = listOf(0f, 0f, 0f, 0f),
    val raceNote: String = "Pick a runner (pays 3x)",
    // Snake
    val snake: List<GridCell> = listOf(GridCell(7, 8), GridCell(6, 8), GridCell(5, 8)),
    val snakeDir: SnakeDir = SnakeDir.RIGHT,
    val food: GridCell = GridCell(11, 8),
    // Flappy
    val birdY: Float = 0.48f,
    val birdVel: Float = 0f,
    val pipes: List<PipeObstacle> = emptyList(),
    // Meteors
    val meteors: List<MeteorRock> = emptyList(),
    val earthHp: Int = 5,
    val meteorTick: Int = 0,
    val nextMeteorId: Int = 1,
    // DOOM
    val doomX: Float = 1.5f,
    val doomY: Float = 1.5f,
    val doomAngle: Float = 0f,
    val doomHp: Int = 100,
    val doomFlash: Int = 0,
    val imps: List<ImpEnemy> = emptyList(),
    // Pong
    val pongPlayerX: Float = 0.5f,
    val pongCpuX: Float = 0.5f,
    val pongBallX: Float = 0.5f,
    val pongBallY: Float = 0.5f,
    val pongVx: Float = 0.022f,
    val pongVy: Float = 0.028f,
    // Breakout
    val brkPaddleX: Float = 0.5f,
    val brkBallX: Float = 0.5f,
    val brkBallY: Float = 0.72f,
    val brkVx: Float = 0.024f,
    val brkVy: Float = -0.028f,
    val bricks: List<Brick> = emptyList(),
    // 2048
    val board2048: List<Int> = List(16) { 0 },
    // Minesweeper
    val mines: List<MineCell> = emptyList(),
    val mineFlagMode: Boolean = false,
    // Tetris
    val tetGrid: List<Int> = List(10 * 16) { 0 },
    val tetKind: Int = 0,
    val tetRot: Int = 0,
    val tetX: Int = 4,
    val tetY: Int = 0,
    // Dino Run
    val dinoY: Float = 0f,
    val dinoVel: Float = 0f,
    val cacti: List<Float> = emptyList(),
    // Space Invaders
    val invShipX: Float = 0.5f,
    val invAliens: List<Alien> = emptyList(),
    val invDir: Float = 0.015f,
    val invBullets: List<Bullet> = emptyList(),
    val invFireTick: Int = 0,
    // Connect 4 (6 rows x 7 cols, 0=empty, 1=player, 2=cpu)
    val c4Board: List<Int> = List(42) { 0 },
    val c4Note: String = "Your turn",
    // Tic-Tac-Toe (9 cells, 0=empty, 1=X, 2=O)
    val tttBoard: List<Int> = List(9) { 0 },
    val tttNote: String = "Tap a square",
    // Simon
    val simonSeq: List<Int> = emptyList(),
    val simonShowIdx: Int = -1,
    val simonInputIdx: Int = 0,
    val simonLit: Int = -1,
    // Memory (16 tiles)
    val memVals: List<Int> = emptyList(),
    val memMatched: List<Boolean> = List(16) { false },
    val memOpen: List<Int> = emptyList(),
    // Lights Out (5x5)
    val lights: List<Boolean> = List(25) { false },
    // Dodge
    val dodgeX: Float = 0.5f,
    val dodgeBlocks: List<FallingBlock> = emptyList(),
    val dodgeTick: Int = 0,
    // Whack-a-Mole (9 holes)
    val moleIdx: Int = -1,
    val moleTtl: Int = 0,
    val moleMisses: Int = 0,
    // Frogger (7 cols x 7 rows, player starts at (3,6))
    val frogX: Int = 3,
    val frogY: Int = 6,
    val frogCars: List<FrogCar> = emptyList(),
    // Stacker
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
 
    // --- Hub Navigation & Economy ---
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
 
    // --- Casino: Blackjack & Dice ---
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
 
    // --- Fake Races ---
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
 
    // --- Arcade Games ---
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
   
 
