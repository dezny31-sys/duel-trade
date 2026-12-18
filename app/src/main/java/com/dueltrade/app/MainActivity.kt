package com.dueltrade.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import java.util.Locale
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DuelApp() }
    }
}

private val background = Color(0xFF09121F)
private val surface = Color(0xFF152338)
private val mint = Color(0xFF53D6A4)
private val gold = Color(0xFFF2C66D)
private val secondaryText = Color(0xFF9AAAC0)
private val lossColor = Color(0xFFFF7B83)

@Composable
fun DuelApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<CloudSession?>(null) }
    var players by remember { mutableStateOf(emptyList<CloudPlayer>()) }
    var trades by remember { mutableStateOf(emptyList<CloudTrade>()) }
    var name by remember { mutableStateOf(Cloud.name(context)) }
    var startingBalance by remember { mutableFloatStateOf(Cloud.balance(context)) }
    var inviteCode by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var isWin by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshPending by remember { mutableStateOf(false) }
    var realtimeConnected by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Connecting to DUEL TRADE…") }
    var roomId by remember { mutableStateOf(Cloud.room(context)) }
    var roomCode by remember { mutableStateOf(Cloud.code(context)) }
    var selectedPeriod by remember { mutableStateOf("WEEK") }

    fun refresh() {
        val activeSession = session ?: return
        val activeRoom = roomId ?: return
        if (refreshing) {
            refreshPending = true
            return
        }
        scope.launch {
            refreshing = true
            try {
                val newPlayers = Cloud.players(activeRoom, activeSession)
                val newTrades = Cloud.trades(activeRoom, activeSession)
                players = newPlayers
                trades = newTrades
                status = if (realtimeConnected) {
                    "Realtime connected · ${newPlayers.size}/2 players"
                } else {
                    "Synced · reconnecting to Realtime"
                }
            } catch (error: Exception) {
                status = error.message ?: "Could not sync challenge."
            } finally {
                refreshing = false
                if (refreshPending) {
                    refreshPending = false
                    refresh()
                }
            }
        }
    }

    fun restoreSession() {
        scope.launch {
            busy = true
            try {
                session = Cloud.auth(context)
                status = "Session restored"
                refresh()
            } catch (error: Exception) {
                status = error.message ?: "Could not restore your session."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            session = Cloud.auth(context)
            status = "Connected · syncing challenge"
            refresh()
        } catch (error: Exception) {
            status = error.message ?: "Could not connect to Supabase."
        }
    }

    DisposableEffect(roomId, session) {
        val activeRoom = roomId
        val activeSession = session
        if (activeRoom == null || activeSession == null) {
            realtimeConnected = false
            onDispose { }
        } else {
            val subscription = Cloud.subscribe(
                activeRoom,
                activeSession,
                onChange = { refresh() },
                onConnectionChanged = { connected ->
                    realtimeConnected = connected
                    if (connected) {
                        status = "Realtime connected"
                        refresh()
                    } else {
                        status = "Realtime unavailable · syncing with polling"
                    }
                }
            )
            onDispose { subscription.close() }
        }
    }

    LaunchedEffect(roomId, session, realtimeConnected) {
        if (roomId != null && session != null && !realtimeConnected) {
            refresh()
            while (!realtimeConnected) {
                delay(15_000)
                if (!realtimeConnected) refresh()
            }
        }
    }

    val rankedPlayers: List<CloudPlayer> = players.sortedByDescending { player ->
        player.startingBalance + trades.filter { it.userId == player.userId }.sumOf { it.pnl }
    }
    val currentUserId: String? = session?.userId
    val myTrades: List<CloudTrade> = trades.filter { it.userId == currentUserId }
    val myStartingBalance = players.firstOrNull { it.userId == currentUserId }?.startingBalance
        ?: startingBalance.toDouble()
    val myNet = myTrades.sumOf { it.pnl }
    val periodTrades = myTrades.inPeriod(selectedPeriod)
    val periodWins = periodTrades.count { it.outcome == "win" }
    val bestTrade: CloudTrade? = myTrades.maxByOrNull { it.pnl }
    val worstTrade: CloudTrade? = myTrades.minByOrNull { it.pnl }
    val yearlyTrades = myTrades.inPeriod("YEAR")
    val yearlyWins = yearlyTrades.count { it.outcome == "win" }

    MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = background, surface = surface)) {
        Scaffold(containerColor = background) { scaffoldPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(scaffoldPadding)
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            "DUEL TRADE",
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp
                        )
                        Text("TWO-PLAYER VIRTUAL TRADING LEAGUE", color = gold, fontSize = 10.sp, letterSpacing = 1.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (refreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .height(12.dp)
                                        .width(12.dp),
                                    strokeWidth = 2.dp,
                                    color = mint
                                )
                            }
                            Text(status, color = if (realtimeConnected) mint else secondaryText, fontSize = 11.sp)
                        }
                        if (session != null && !realtimeConnected) {
                            TextButton(enabled = !busy, onClick = { restoreSession() }) {
                                Text("RETRY CONNECTION", color = mint)
                            }
                        }
                    }
                }

                if (session == null) {
                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("AUTHENTICATION REQUIRED", color = gold, fontWeight = FontWeight.Bold)
                                Text(
                                    "DUEL TRADE uses a Supabase anonymous account on this device. Enable anonymous sign-ins in Supabase Auth.",
                                    color = secondaryText,
                                    fontSize = 12.sp
                                )
                                Button(enabled = !busy, onClick = { restoreSession() }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (busy) "CONNECTING…" else "RETRY CONNECTION")
                                }
                            }
                        }
                    }
                }

                if (roomId == null) {
                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                                Text("YOUR PLAYER", color = gold, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it.take(24) },
                                    label = { Text("Display name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("STARTING BALANCE  ·  ${money(startingBalance.toDouble())}", color = secondaryText, fontSize = 12.sp)
                                Slider(
                                    value = startingBalance,
                                    onValueChange = { startingBalance = it },
                                    valueRange = 5f..500f
                                )
                                Button(
                                    enabled = !busy && session != null && name.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            try {
                                                val created = Cloud.create(context, session!!, name.trim(), startingBalance)
                                                roomId = created.first
                                                roomCode = created.second
                                                status = "Challenge created"
                                                refresh()
                                            } catch (error: Exception) {
                                                status = error.message ?: "Could not create challenge."
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (busy) "PLEASE WAIT…" else "CREATE PRIVATE CHALLENGE") }
                                HorizontalDivider(color = secondaryText.copy(alpha = 0.22f))
                                OutlinedTextField(
                                    value = inviteCode,
                                    onValueChange = { input ->
                                        inviteCode = input.uppercase().filter(Char::isLetterOrDigit).take(8)
                                    },
                                    label = { Text("Friend's invite code") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    enabled = !busy && session != null && name.isNotBlank() && inviteCode.length == 8,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            try {
                                                val joined = Cloud.join(
                                                    context,
                                                    session!!,
                                                    inviteCode,
                                                    name.trim(),
                                                    startingBalance
                                                )
                                                roomId = joined.first
                                                roomCode = joined.second
                                                status = "Joined challenge"
                                                refresh()
                                            } catch (error: Exception) {
                                                status = error.message ?: "Could not join challenge."
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("JOIN FRIEND'S CHALLENGE") }
                            }
                        }
                    }
                } else {
                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("PRIVATE CHALLENGE", color = mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(roomCode ?: "INVITE CODE", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                                Text("Share this code with one friend.", color = secondaryText, fontSize = 12.sp)
                                OutlinedButton(
                                    onClick = {
                                        roomCode?.let { code ->
                                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                as android.content.ClipboardManager
                                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Invite code", code))
                                            status = "Invite code copied"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("COPY INVITE CODE") }
                                Text("PLAYERS  ·  ${players.size}/2", color = gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionTitle("LIVE LEADERBOARD")
                                if (rankedPlayers.isEmpty()) {
                                    Text("Waiting for the challenge to sync…", color = secondaryText, fontSize = 12.sp)
                                }
                                for (index in rankedPlayers.indices) {
                                    val player: CloudPlayer = rankedPlayers[index]
                                    val playerTrades: List<CloudTrade> =
                                        trades.filter { trade: CloudTrade -> trade.userId == player.userId }
                                    val net: Double = playerTrades.sumOf { trade -> trade.pnl }
                                    val wins: Int = playerTrades.count { trade -> trade.outcome == "win" }
                                    val losses: Int = playerTrades.count { trade -> trade.outcome == "loss" }
                                    val rate: Int = if (playerTrades.isEmpty()) 0 else (wins * 100) / playerTrades.size
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text("${index + 1}. ${player.name}", color = Color.White, fontWeight = FontWeight.Bold)
                                            Text("$wins wins · $losses losses · $rate% win rate", color = secondaryText, fontSize = 11.sp)
                                            Text(
                                                "Start ${money(player.startingBalance)}  ·  Net ${signedMoney(net)}",
                                                color = secondaryText,
                                                fontSize = 10.sp
                                            )
                                        }
                                        Text(
                                            money(player.startingBalance + net),
                                            color = if (net >= 0) mint else lossColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (index < rankedPlayers.lastIndex) HorizontalDivider(color = secondaryText.copy(alpha = 0.15f))
                                }
                                TextButton(enabled = !refreshing, onClick = { refresh() }) {
                                    Text(if (refreshing) "SYNCING…" else "SYNC NOW")
                                }
                            }
                        }
                    }

                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                SectionTitle("LOG VIRTUAL TRADE")
                                OutlinedTextField(
                                    value = symbol,
                                    onValueChange = { symbol = it.uppercase().take(20) },
                                    label = { Text("Market symbol") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = amount,
                                    onValueChange = { value ->
                                        amount = value.filter { it.isDigit() || it == '.' }.take(12)
                                    },
                                    label = { Text("Trade result · USD") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row {
                                    FilterChip(selected = isWin, onClick = { isWin = true }, label = { Text("WIN  +") })
                                    Spacer(Modifier.width(8.dp))
                                    FilterChip(selected = !isWin, onClick = { isWin = false }, label = { Text("LOSS  −") })
                                }
                                Button(
                                    enabled = !busy && session != null && symbol.isNotBlank(),
                                    onClick = {
                                        val result = amount.toDoubleOrNull()
                                        if (result == null || !result.isFinite() || result <= 0) {
                                            status = "Enter a valid positive trade result."
                                        } else {
                                            scope.launch {
                                                busy = true
                                                try {
                                                    Cloud.add(
                                                        roomId!!,
                                                        session!!,
                                                        symbol.trim(),
                                                        if (isWin) "win" else "loss",
                                                        result
                                                    )
                                                    amount = ""
                                                    refresh()
                                                    status = "Trade saved · syncing to your opponent"
                                                } catch (error: Exception) {
                                                    status = error.message ?: "Trade could not be saved."
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (busy) "SAVING…" else "SAVE & SHARE RESULT") }
                                Text("Simulated performance only · No broker or real-money trading.", color = secondaryText, fontSize = 10.sp)
                            }
                        }
                    }

                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionTitle("PERFORMANCE")
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    listOf("DAY", "WEEK", "MONTH", "YEAR").forEach { period ->
                                        FilterChip(
                                            selected = selectedPeriod == period,
                                            onClick = { selectedPeriod = period },
                                            label = { Text(period, fontSize = 9.sp) }
                                        )
                                    }
                                }
                                val net = periodTrades.sumOf { it.pnl }
                                Text(signedMoney(net), color = if (net >= 0) mint else lossColor, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${periodTrades.size} trades · $periodWins wins · ${periodTrades.size - periodWins} losses · ${winRate(periodWins, periodTrades.size)}% win rate",
                                    color = secondaryText,
                                    fontSize = 11.sp
                                )
                                HorizontalDivider(color = secondaryText.copy(alpha = 0.18f))
                                Text("Starting balance  ${money(myStartingBalance)}", color = secondaryText, fontSize = 12.sp)
                                Text(
                                    "Current balance  ${money(myStartingBalance + myNet)}",
                                    color = if (myNet >= 0) mint else lossColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text("Best trade  ${bestTrade?.let { "${it.symbol} · ${signedMoney(it.pnl)}" } ?: "—"}", color = mint, fontSize = 12.sp)
                                Text("Toughest trade  ${worstTrade?.let { "${it.symbol} · ${signedMoney(it.pnl)}" } ?: "—"}", color = lossColor, fontSize = 12.sp)
                            }
                        }
                    }

                    item {
                        Panel {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("YOUR YEAR IN TRADES", color = gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${LocalDate.now().year} RECAP",
                                    color = Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    "${yearlyTrades.size} trades · ${winRate(yearlyWins, yearlyTrades.size)}% win rate",
                                    color = secondaryText,
                                    fontSize = 12.sp
                                )
                                Text(
                                    signedMoney(yearlyTrades.sumOf { it.pnl }),
                                    color = if (yearlyTrades.sumOf { it.pnl } >= 0) mint else lossColor,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Standout: ${yearlyTrades.maxByOrNull { it.pnl }?.let { "${it.symbol} · ${signedMoney(it.pnl)}" } ?: "your next trade"}",
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                                Text("A year of practice, tracked one virtual trade at a time.", color = secondaryText, fontSize = 11.sp)
                            }
                        }
                    }

                    item { SectionTitle("SHARED TRADE HISTORY") }
                    if (trades.isEmpty()) {
                        item { Text("No trades yet. Log a virtual result to get started.", color = secondaryText, fontSize = 12.sp) }
                    }
                    items(trades.take(50)) { trade ->
                        val playerName = players.firstOrNull { it.userId == trade.userId }?.name ?: "PLAYER"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(trade.symbol, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text("$playerName · ${trade.createdAt.take(10)} · ${trade.outcome.uppercase()}", color = secondaryText, fontSize = 10.sp)
                            }
                            Text(
                                signedMoney(trade.pnl),
                                color = if (trade.pnl >= 0) mint else lossColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                Cloud.leave(context)
                                roomId = null
                                roomCode = null
                                players = emptyList()
                                trades = emptyList()
                                status = "Challenge removed from this device"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("LEAVE CHALLENGE ON THIS DEVICE") }
                    }
                }

                item {
                    Text(
                        "DUEL TRADE  ·  PRACTICE, DON'T EXECUTE",
                        color = secondaryText,
                        fontSize = 9.sp,
                        letterSpacing = 1.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = surface)
    ) {
        Column(Modifier.padding(17.dp), content = content)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
}

private fun money(value: Double): String = "$" + String.format(Locale.US, "%.2f", value)

private fun signedMoney(value: Double): String =
    (if (value >= 0) "+" else "−") + money(abs(value))

private fun winRate(wins: Int, total: Int): Int = if (total == 0) 0 else wins * 100 / total

private fun List<CloudTrade>.inPeriod(period: String): List<CloudTrade> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val start = when (period) {
        "DAY" -> today
        "WEEK" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        "MONTH" -> today.withDayOfMonth(1)
        else -> today.withDayOfYear(1)
    }.atStartOfDay(zone).toInstant()
    val end = when (period) {
        "DAY" -> today.plusDays(1)
        "WEEK" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1)
        "MONTH" -> today.withDayOfMonth(1).plusMonths(1)
        else -> today.withDayOfYear(1).plusYears(1)
    }.atStartOfDay(zone).toInstant()
    return filter { trade ->
        try {
            val date = Instant.parse(trade.createdAt)
            !date.isBefore(start) && date.isBefore(end)
        } catch (_: Exception) {
            false
        }
    }
}
