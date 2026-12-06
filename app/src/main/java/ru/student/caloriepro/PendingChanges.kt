package ru.student.caloriepro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Durable JSON outbox. Cache and pending changes have separate keys for every account. */
class PendingChanges(context: Context) {
    private val storage = context.getSharedPreferences("remote_queue", Context.MODE_PRIVATE)
    companion object { private val lock = Any() }
    private fun read(owner: String) = JSONObject(storage.getString(owner, "{}") ?: "{}")
    private fun write(owner: String, value: JSONObject) { check(storage.edit().putString(owner,value.toString()).commit()) }
    fun batch(owner: String): JSONObject = synchronized(lock) { read(owner) }
    fun count(owner: String) = batch(owner).optJSONArray("operations")?.length() ?: 0
    fun status(owner: String) = batch(owner).optString("status")
    fun error(owner: String) = batch(owner).optString("error")
    fun enqueue(owner: String, revision: Long, kind: String, body: JSONObject) = synchronized(lock) {
        val queue=read(owner)
        val operations=queue.optJSONArray("operations") ?: JSONArray()
        check(operations.length()<200) { "Outbox is full" }
        if(operations.length()==0) queue.put("baseRevision",revision)
        operations.put(JSONObject().put("id",UUID.randomUUID().toString()).put("kind",kind).put("body",JSONObject(body.toString())))
        queue.put("operations",operations)
        if(queue.optString("status")!="conflict") queue.put("status","pending").remove("error")
        write(owner,queue)
    }
    fun mark(owner: String, status: String, error: String, server: JSONObject?=null) = synchronized(lock) {
        val q=read(owner).put("status",status).put("error",error)
        if(server!=null) q.put("serverState",server)
        write(owner,q)
    }
    fun acknowledge(owner: String, ids: Set<String>, revision: Long) = synchronized(lock) {
        val q=read(owner);val old=q.optJSONArray("operations") ?: JSONArray();val remaining=JSONArray()
        for(i in 0 until old.length()) if(old.getJSONObject(i).getString("id") !in ids) remaining.put(old.getJSONObject(i))
        write(owner,JSONObject().put("baseRevision",revision).put("operations",remaining).put("status",if(remaining.length()==0)"" else "pending"))
    }
    fun rebase(owner: String) = synchronized(lock) {
        val q=read(owner);val server=q.getJSONObject("serverState")
        q.put("baseRevision",server.getLong("revision")).put("status","pending").remove("error")
        write(owner,q)
    }
    fun discard(owner: String) = synchronized(lock) { check(storage.edit().remove(owner).commit()) }
    fun project(owner: String, base: JSONObject): JSONObject = project(base,batch(owner).optJSONArray("operations") ?: JSONArray())
    /** A pure projection keeps calculations and UI independent of the transport. */
    fun project(base: JSONObject, operations: JSONArray): JSONObject {
        val state=JSONObject(base.toString())
        var meals=state.optJSONArray("meals") ?: JSONArray()
        for(i in 0 until operations.length()) {
            val op=operations.getJSONObject(i);val body=op.getJSONObject("body")
            when(op.getString("kind")) {
                "meal_clear" -> meals=JSONArray()
                "meal_save", "meal_delete" -> {
                    val next=JSONArray();val id=body.getString("id");var replaced=false
                    for(j in 0 until meals.length()) {
                        val m=meals.getJSONObject(j)
                        if(m.getString("id")==id) { if(op.getString("kind")=="meal_save") next.put(body);replaced=true } else next.put(m)
                    }
                    if(!replaced && op.getString("kind")=="meal_save") next.put(body)
                    meals=next
                }
                "profile" -> {
                    val profile=state.optJSONObject("profile") ?: JSONObject()
                    body.keys().forEach { key -> profile.put(key,body.get(key)) };state.put("profile",profile)
                }
                "preferences" -> state.put("profile",(state.optJSONObject("profile") ?: JSONObject()).put("preferences",body))
            }
        }
        return state.put("meals",meals)
    }
}
