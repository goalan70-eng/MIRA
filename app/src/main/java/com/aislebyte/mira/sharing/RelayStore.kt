package com.aislebyte.mira.sharing

import android.content.Context
import android.util.AtomicFile
import com.aislebyte.mira.data.KeystoreCipher
import java.io.File
import java.io.FileNotFoundException
import org.json.JSONArray
import org.json.JSONObject

internal class RelayStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "answer-relay-v1.bin"))
    private val cipher = KeystoreCipher("mira_answer_relay_v1")

    fun load(): RelaySession? = synchronized(lock) {
        val input = try { file.openRead() } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e else return@synchronized null
        }
        input.use {
            require(it.channel.size() in 1L..4_000_000L)
            val json = JSONObject(cipher.decrypt(it.readBytes(), "answer-relay:v1").toString(Charsets.UTF_8))
            val rows = json.getJSONArray("entries")
            require(rows.length() in 1..RelaySession.MAX_ENTRIES)
            RelaySession(json.getString("id"), RelayBot.valueOf(json.getString("author")), List(rows.length(), rows::getString))
        }
    }

    fun replace(previous: RelaySession?, next: RelaySession?) = synchronized(lock) {
        val current = load()
        check(current?.id == previous?.id && current?.entries?.size == previous?.entries?.size)
        if (next == null) {
            file.delete()
            check(!file.baseFile.exists())
        } else {
            val json = JSONObject().put("id", next.id).put("author", next.author.name).put("entries", JSONArray(next.entries))
            val payload = cipher.encrypt(json.toString().toByteArray(Charsets.UTF_8), "answer-relay:v1")
            val out = file.startWrite()
            try { out.write(payload); file.finishWrite(out) }
            catch (e: Throwable) { file.failWrite(out); throw e }
        }
    }

    private companion object { val lock = Any() }
}
