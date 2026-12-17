package com.dueltrade.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
data class Trade(val who:Int,val market:String,val pnl:Double,val at:Long)
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{App()}}}
val bg=Color(0xFF0A111D);val panel=Color(0xFF172337);val mint=Color(0xFF48D7A5);val muted=Color(0xFF91A0B5)
@Composable fun App(){
 val ctx=LocalContext.current;val pref=remember{ctx.getSharedPreferences("duel",0)}
 var names by remember{mutableStateOf(listOf(pref.getString("a","YOU")!!,pref.getString("b","FRIEND")!!))}
 var balances by remember{mutableStateOf(listOf(pref.getFloat("ba",20f),pref.getFloat("bb",20f)))}
 var trades by remember{mutableStateOf(load(pref.getString("tr","[]")!!))}
 var page by remember{mutableIntStateOf(0)};var who by remember{mutableIntStateOf(0)};var market by remember{mutableStateOf("EURUSD")};var amount by remember{mutableStateOf("")};var win by remember{mutableStateOf(true)};var period by remember{mutableStateOf("WEEK")}
 fun pnl(i:Int)=trades.filter{it.who==i}.sumOf{it.pnl}
 fun save(){val a=JSONArray();trades.forEach{a.put(JSONObject().put("w",it.who).put("m",it.market).put("p",it.pnl).put("t",it.at))};pref.edit().putString("a",names[0]).putString("b",names[1]).putFloat("ba",balances[0]).putFloat("bb",balances[1]).putString("tr",a.toString()).apply()}
 val c=Calendar.getInstance()
 val recent=trades.filter{t->val d=Calendar.getInstance().apply{timeInMillis=t.at};when(period){"DAY"->d.get(6)==c.get(6)&&d.get(1)==c.get(1);"WEEK"->d.get(3)==c.get(3)&&d.get(1)==c.get(1);"MONTH"->d.get(2)==c.get(2)&&d.get(1)==c.get(1);else->d.get(1)==c.get(1)}}
 MaterialTheme(colorScheme=darkColorScheme(primary=mint,background=bg,surface=panel)){
 Scaffold(containerColor=bg,bottomBar={NavigationBar(containerColor=panel){listOf("HOME","LOG","HISTORY","RECAP").forEachIndexed{i,s->NavigationBarItem(selected=page==i,onClick={page=i},icon={},label={Text(s,fontSize=9.sp)})}}}){pad->
 Column(Modifier.fillMaxSize().padding(pad).padding(18.dp)){
 Text("DUEL TRADE",fontSize=24.sp,fontWeight=FontWeight.Black,color=Color.White,letterSpacing=2.sp);Text("THE TWO-PLAYER TRADING LEAGUE",fontSize=9.sp,color=muted)
 Spacer(Modifier.height(20.dp))
 when(page){
 0->{Card(colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(18.dp)){Text("COMBINED VIRTUAL BALANCE",color=muted,fontSize=10.sp);Text("$"+String.format("%.2f",balances[0]+balances[1]+pnl(0)+pnl(1)),fontSize=32.sp,fontWeight=FontWeight.Bold);Text("Offline demo ledger · starting balances editable below",color=muted,fontSize=10.sp)}}
 Text("LEADERBOARD",modifier=Modifier.padding(top=20.dp,bottom=8.dp),color=Color.White,fontWeight=FontWeight.Bold)
 (0..1).sortedByDescending{balances[it]+pnl(it)}.forEachIndexed{i,x->Card(Modifier.fillMaxWidth().padding(bottom=8.dp),colors=CardDefaults.cardColors(containerColor=panel)){Row(Modifier.padding(15.dp),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text((i+1).toString()+". "+names[x],fontWeight=FontWeight.Bold);Text(trades.count{it.who==x&&it.pnl>0}.toString()+" wins · "+trades.count{it.who==x&&it.pnl<0}+" losses",color=muted,fontSize=11.sp)};Text("$"+String.format("%.2f",balances[x]+pnl(x)),fontWeight=FontWeight.Bold)}}}
 Text("PLAYER STARTING BALANCES",color=muted,fontSize=10.sp,modifier=Modifier.padding(top=12.dp))
 (0..1).forEach{i->Text(names[i]+" · $"+balances[i],color=Color.White);Slider(value=balances[i],onValueChange={v->balances=balances.toMutableList().also{it[i]=v}},valueRange=5f..500f)}
 Button(onClick={save},modifier=Modifier.fillMaxWidth()){Text("SAVE SETTINGS")}
 Text("Each phone currently stores its own data. Online sync is not connected yet.",color=muted,fontSize=10.sp,modifier=Modifier.padding(top=8.dp))}
 1->{Text("LOG CLOSED TRADE",fontSize=23.sp,fontWeight=FontWeight.Bold);Row{(0..1).forEach{i->FilterChip(selected=who==i,onClick={who=i},label={Text(names[i])})}}
 OutlinedTextField(market,{market=it},label={Text("Market / symbol")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(amount,{amount=it.filter{ch->ch.isDigit()||ch=='.'}},label={Text("Result amount in USD")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
 Row{FilterChip(selected=win,onClick={win=true},label={Text("WIN +")});FilterChip(selected=!win,onClick={win=false},label={Text("LOSS −")})}
 Button(onClick={val v=amount.toDoubleOrNull();if(v!=null&&v>0){trades=listOf(Trade(who,market,if(win)v else -v,System.currentTimeMillis()))+trades;save();amount="";page=2}},modifier=Modifier.fillMaxWidth()){Text("SAVE RESULT")}
 Text("Enter the net result after closing a trade. Virtual tracking only.",color=muted,fontSize=11.sp)}
 2->{Text("TRADE HISTORY",fontSize=23.sp,fontWeight=FontWeight.Bold);LazyColumn{items(trades){t->Card(Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=panel)){Row(Modifier.padding(13.dp),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text(t.market,fontWeight=FontWeight.Bold);Text(names[t.who]+" · "+SimpleDateFormat("dd MMM yyyy",Locale.getDefault()).format(Date(t.at)),fontSize=10.sp,color=muted)};Text((if(t.pnl>=0)"+" else "−")+"$"+String.format("%.2f",kotlin.math.abs(t.pnl)),color=if(t.pnl>=0)mint else Color.Red)}}}}}
 else->{Text("YOUR TRADING RECAP",fontSize=23.sp,fontWeight=FontWeight.Bold);Row{listOf("DAY","WEEK","MONTH","YEAR").forEach{s->FilterChip(selected=period==s,onClick={period=s},label={Text(s)})}}
 val net=recent.sumOf{it.pnl};val wins=recent.count{it.pnl>0};val losses=recent.count{it.pnl<0}
 Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=panel)){Column(Modifier.padding(18.dp)){Text(period+" RECAP",color=mint);Text((if(net>=0)"+" else "−")+"$"+String.format("%.2f",kotlin.math.abs(net)),fontSize=34.sp,fontWeight=FontWeight.Bold,color=if(net>=0)mint else Color.Red);Text("Net profit / loss",color=muted);Spacer(Modifier.height(18.dp));Text("TRADES   "+recent.size);Text("WINS   "+wins);Text("LOSSES   "+losses);Text("WIN RATE   "+if(recent.isEmpty())"—" else (wins*100/recent.size).toString()+"%");Text("BEST TRADE   "+(recent.maxByOrNull{it.pnl}?.market?: "—"));Text("TOUGHEST TRADE   "+(recent.minByOrNull{it.pnl}?.market?: "—"))}}
 Text("Your year-end snapshot is ready whenever you choose YEAR.",color=muted,fontSize=11.sp,modifier=Modifier.padding(top=12.dp))}
 }
 }}
}
fun load(s:String):List<Trade> = try{val a=JSONArray(s);(0 until a.length()).map{val o=a.getJSONObject(it);Trade(o.getInt("w"),o.getString("m"),o.getDouble("p"),o.getLong("t"))}}catch(e:Exception){emptyList()}
