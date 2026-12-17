package com.dueltrade.app
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
data class CloudSession(val accessToken:String,val refreshToken:String,val userId:String)
data class CloudPlayer(val userId:String,val name:String,val startingBalance:Double)
data class CloudTrade(val userId:String,val symbol:String,val outcome:String,val amount:Double,val createdAt:String){val pnl:Double get()=if(outcome=="win")amount else -amount}
object Cloud{
 const val BASE="https://tkgnewlczzegdkyidroh.supabase.co"
 const val KEY="sb_publishable_1J7fglLq_wRWdVkjqGoPwg_EB6GivXw"
 private fun p(c:Context)=c.getSharedPreferences("duel_cloud",0)
 private suspend fun req(m:String,path:String,b:JSONObject?=null,t:String?=null):String=withContext(Dispatchers.IO){
  val c=URL(BASE+path).openConnection() as HttpURLConnection
  try{c.requestMethod=m;c.connectTimeout=15000;c.readTimeout=15000;c.setRequestProperty("apikey",KEY);c.setRequestProperty("Accept","application/json");if(t!=null)c.setRequestProperty("Authorization","Bearer "+t);if(b!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(b.toString().toByteArray())}};val code=c.responseCode;val s=if(code in 200..299)c.inputStream else c.errorStream;val out=s?.bufferedReader()?.use{it.readText()}?:"";if(code !in 200..299)throw IllegalStateException("Server "+code+": "+try{JSONObject(out).optString("message",out)}catch(_:Exception){out});out}finally{c.disconnect()}
 }
 suspend fun auth(c:Context):CloudSession{val prefs=p(c);val old=prefs.getString("refresh",null);val raw=if(!old.isNullOrBlank())try{req("POST","/auth/v1/token?grant_type=refresh_token",JSONObject().put("refresh_token",old))}catch(_:Exception){req("POST","/auth/v1/signup",JSONObject().put("data",JSONObject()))}else req("POST","/auth/v1/signup",JSONObject().put("data",JSONObject()));val o=JSONObject(raw);val u=o.optJSONObject("user")?:throw Exception("Anonymous sign-in unavailable; enable it in Supabase Auth settings.");val s=CloudSession(o.getString("access_token"),o.optString("refresh_token",old?:""),u.getString("id"));prefs.edit().putString("refresh",s.refreshToken).putString("user",s.userId).apply();s}
 fun room(c:Context)=p(c).getString("room",null);fun code(c:Context)=p(c).getString("code",null);fun name(c:Context)=p(c).getString("name","PLAYER")?:"PLAYER";fun balance(c:Context)=p(c).getFloat("balance",20f)
 fun save(c:Context,r:String,k:String,n:String,b:Float){p(c).edit().putString("room",r).putString("code",k).putString("name",n).putFloat("balance",b).apply()}
 fun leave(c:Context){p(c).edit().remove("room").remove("code").apply()}
 suspend fun create(c:Context,s:CloudSession,n:String,b:Float):Pair<String,String>{val a=JSONArray(req("POST","/rest/v1/rpc/create_duel_room",JSONObject().put("p_display_name",n).put("p_starting_balance",b),s.accessToken));val o=a.getJSONObject(0);val r=o.getString("room_id");val k=o.getString("invite_code");save(c,r,k,n,b);return r to k}
 suspend fun join(c:Context,s:CloudSession,k:String,n:String,b:Float):Pair<String,String>{val a=JSONArray(req("POST","/rest/v1/rpc/join_duel_room",JSONObject().put("p_invite_code",k).put("p_display_name",n).put("p_starting_balance",b),s.accessToken));val o=a.getJSONObject(0);val r=o.getString("room_id");val code=o.getString("invite_code");save(c,r,code,n,b);return r to code}
 suspend fun players(r:String,s:CloudSession):List<CloudPlayer>{val a=JSONArray(req("GET","/rest/v1/duel_members?select=user_id,display_name,starting_balance&room_id=eq."+r,t=s.accessToken));return(0 until a.length()).map{val o=a.getJSONObject(it);CloudPlayer(o.getString("user_id"),o.getString("display_name"),o.getDouble("starting_balance"))}}
 suspend fun trades(r:String,s:CloudSession):List<CloudTrade>{val a=JSONArray(req("GET","/rest/v1/duel_trades?select=user_id,symbol,outcome,amount,created_at&room_id=eq."+r+"&order=created_at.desc",t=s.accessToken));return(0 until a.length()).map{val o=a.getJSONObject(it);CloudTrade(o.getString("user_id"),o.getString("symbol"),o.getString("outcome"),o.getDouble("amount"),o.getString("created_at"))}}
 suspend fun add(r:String,s:CloudSession,symbol:String,outcome:String,amount:Double){req("POST","/rest/v1/duel_trades",JSONObject().put("room_id",r).put("user_id",s.userId).put("symbol",symbol).put("outcome",outcome).put("amount",amount),s.accessToken)}
}