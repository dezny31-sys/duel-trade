package com.dueltrade.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{DuelApp()}}}
private val bg=Color(0xFF0A111D);private val panel=Color(0xFF172337);private val mint=Color(0xFF48D7A5);private val muted=Color(0xFF91A0B5)
@Composable fun DuelApp(){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope()
 var session by remember{mutableStateOf<CloudSession?>(null)};var players by remember{mutableStateOf(emptyList<CloudPlayer>())};var trades by remember{mutableStateOf(emptyList<CloudTrade>())}
 var name by remember{mutableStateOf(Cloud.name(ctx))};var balance by remember{mutableFloatStateOf(Cloud.balance(ctx))};var invite by remember{mutableStateOf("")};var symbol by remember{mutableStateOf("EURUSD")};var amount by remember{mutableStateOf("")};var win by remember{mutableStateOf(true)}
 var busy by remember{mutableStateOf(false)};var status by remember{mutableStateOf("Connecting…")};var room by remember{mutableStateOf(Cloud.room(ctx))};var code by remember{mutableStateOf(Cloud.code(ctx))};var period by remember{mutableStateOf("WEEK")}
 fun refresh(){val s=session?:return;val r=room?:return;scope.launch{try{players=Cloud.players(r,s);trades=Cloud.trades(r,s);status="Synced · "+players.size+"/2 players"}catch(e:Exception){status=e.message?:"Sync failed"}}}
 LaunchedEffect(Unit){try{session=Cloud.auth(ctx);status="Connected securely";if(room!=null)refresh()}catch(e:Exception){status=e.message?:"Connection failed"}}
 LaunchedEffect(room,session){if(room!=null&&session!=null)while(true){refresh();delay(8000)}}
 val ranked=players.sortedByDescending{p->p.startingBalance+trades.filter{it.userId==p.userId}.sumOf{it.pnl}}
 val recent=trades.filter{t->try{val age=System.currentTimeMillis()-java.time.Instant.parse(t.createdAt).toEpochMilli();when(period){"DAY"->age<86400000L;"WEEK"->age<604800000L;"MONTH"->age<2678400000L;else->age<31557600000L}}catch(_:Exception){false}}
 MaterialTheme(colorScheme=darkColorScheme(primary=mint,background=bg,surface=panel)){Scaffold(containerColor=bg){pad->LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(top=18.dp,bottom=30.dp)){
 item{Text("DUEL TRADE",fontSize=26.sp,fontWeight=FontWeight.Black,color=Color.White,letterSpacing=2.sp);Text("TWO-PLAYER VIRTUAL TRADING LEAGUE",fontSize=9.sp,color=muted);Text(status,fontSize=11.sp,color=if(status.startsWith("Synced")||status=="Connected securely")mint else muted)}
 if(room==null){item{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
 Text("CREATE OR JOIN A CHALLENGE",fontWeight=FontWeight.Bold,color=Color.White);OutlinedTextField(name,{name=it.take(24)},label={Text("Your player name")},singleLine=true,modifier=Modifier.fillMaxWidth())
 Text("STARTING BALANCE · $"+balance.toInt(),color=muted,fontSize=11.sp);Slider(value=balance,onValueChange={balance=it},valueRange=5f..500f)
 Button(enabled=!busy&&session!=null,onClick={scope.launch{busy=true;try{val p=Cloud.create(ctx,session!!,name,balance);room=p.first;code=p.second;status="Challenge created";refresh()}catch(e:Exception){status=e.message?:"Create failed"};busy=false}},modifier=Modifier.fillMaxWidth()){Text("CREATE NEW CHALLENGE")}
 HorizontalDivider(color=muted.copy(alpha=.25f));OutlinedTextField(invite,{invite=it.uppercase().filter{c->c.isLetterOrDigit()}.take(8)},label={Text("Friend's 8-character code")},singleLine=true,modifier=Modifier.fillMaxWidth())
 OutlinedButton(enabled=!busy&&session!=null&&invite.length==8,onClick={scope.launch{busy=true;try{val p=Cloud.join(ctx,session!!,invite,name,balance);room=p.first;code=p.second;status="Joined challenge";refresh()}catch(e:Exception){status=e.message?:"Join failed"};busy=false}},modifier=Modifier.fillMaxWidth()){Text("JOIN FRIEND'S CHALLENGE")}
 }}}}else{
 item{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp)){Text("PRIVATE CHALLENGE",color=mint,fontSize=10.sp,fontWeight=FontWeight.Bold);Text(code?:"--------",fontSize=28.sp,fontWeight=FontWeight.Black,color=Color.White,letterSpacing=4.sp);Text("Share this code with your friend.",fontSize=11.sp,color=muted)
 OutlinedButton(onClick={code?.let{val clip=android.content.ClipData.newPlainText("Invite code",it);(ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip);status="Invite code copied"}},modifier=Modifier.fillMaxWidth()){Text("COPY INVITE CODE")};Text("PLAYERS "+players.size+"/2",color=muted,fontSize=11.sp)}}}
 item{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp)){Text("LIVE LEADERBOARD",fontWeight=FontWeight.Bold,color=Color.White);ranked.forEachIndexed{idx,p->val net=trades.filter{it.userId==p.userId}.sumOf{it.pnl};Row(Modifier.fillMaxWidth().padding(vertical=9.dp),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text((idx+1).toString()+". "+p.name,color=Color.White,fontWeight=FontWeight.Bold);Text(trades.count{it.userId==p.userId&&it.outcome=="win"}.toString()+" wins · "+trades.count{it.userId==p.userId&&it.outcome=="loss"}+" losses",fontSize=10.sp,color=muted)};Text("$"+String.format(Locale.US,"%.2f",p.startingBalance+net),color=if(net>=0)mint else Color.Red,fontWeight=FontWeight.Bold)}};TextButton(onClick={refresh()}){Text("SYNC NOW")}}}}
 item{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text("LOG CLOSED VIRTUAL TRADE",fontWeight=FontWeight.Bold,color=Color.White);OutlinedTextField(symbol,{symbol=it.uppercase().take(20)},label={Text("Market / symbol")},singleLine=true,modifier=Modifier.fillMaxWidth());OutlinedTextField(amount,{amount=it.filter{c->c.isDigit()||c=='.'}},label={Text("Net result · USD")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
 Row{FilterChip(selected=win,onClick={win=true},label={Text("WIN +")});Spacer(Modifier.width(8.dp));FilterChip(selected=!win,onClick={win=false},label={Text("LOSS −")})}
 Button(enabled=!busy&&session!=null,onClick={val v=amount.toDoubleOrNull();if(v==null||v<=0)status="Enter a positive result amount." else scope.launch{busy=true;try{Cloud.add(room!!,session!!,symbol,if(win)"win" else "loss",v);amount="";refresh();status="Trade saved and shared"}catch(e:Exception){status=e.message?:"Save failed"};busy=false}},modifier=Modifier.fillMaxWidth()){Text("SAVE & SHARE RESULT")}
 Text("Virtual tracking only · No broker connection.",fontSize=10.sp,color=muted)}}}
 item{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(16.dp)){Text("SHARED PERFORMANCE RECAP",fontWeight=FontWeight.Bold,color=Color.White);Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){listOf("DAY","WEEK","MONTH","YEAR").forEach{FilterChip(selected=period==it,onClick={period=it},label={Text(it,fontSize=9.sp)})}};val net=recent.sumOf{it.pnl};val wins=recent.count{it.outcome=="win"};Text((if(net>=0)"+" else "−")+"$"+String.format(Locale.US,"%.2f",kotlin.math.abs(net)),fontSize=28.sp,fontWeight=FontWeight.Bold,color=if(net>=0)mint else Color.Red);Text(recent.size.toString()+" trades · "+wins+" wins · "+(recent.size-wins)+" losses · "+if(recent.isEmpty())"—" else (wins*100/recent.size).toString()+"% win rate",fontSize=11.sp,color=muted)}}}
 item{Text("RECENT SHARED TRADES",fontWeight=FontWeight.Bold,color=Color.White)}
 items(trades.take(30)){t->val player=players.firstOrNull{it.userId==t.userId}?.name?:"PLAYER";Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text(t.symbol,color=Color.White,fontWeight=FontWeight.SemiBold);Text(player+" · "+t.createdAt.take(10),fontSize=10.sp,color=muted)};Text((if(t.pnl>=0)"+" else "−")+"$"+String.format(Locale.US,"%.2f",kotlin.math.abs(t.pnl)),color=if(t.pnl>=0)mint else Color.Red,fontWeight=FontWeight.Bold)}}
 item{OutlinedButton(onClick={Cloud.leave(ctx);room=null;code=null;players=emptyList();trades=emptyList();status="Left challenge on this device"},modifier=Modifier.fillMaxWidth()){Text("LEAVE CHALLENGE ON THIS DEVICE")}}
 }
 item{Text("DUEL TRADE · SIMULATED RESULTS ONLY",fontSize=9.sp,color=muted)}
 }}}
}
