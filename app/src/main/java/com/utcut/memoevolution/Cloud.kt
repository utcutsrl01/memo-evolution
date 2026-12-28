package com.utcut.memoevolution

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import org.json.JSONArray
import org.json.JSONObject

/**
 * Online copy of the data in Firestore, at users/{uid}/items/{id}, one document per item,
 * with the item's JSON in the field "data". Firestore keeps its own offline cache, so writes
 * made without network are sent when it comes back.
 * Works only when app/google-services.json was present at build time.
 */
object Cloud {
    private var ready = false
    private var listener: ListenerRegistration? = null

    fun init(context: Context): Boolean {
        if (ready) return true
        ready = try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (_: Exception) {
            false
        }
        return ready
    }

    val configured get() = ready

    fun uid(): String? = if (ready) FirebaseAuth.getInstance().currentUser?.uid else null

    fun email(): String? = if (ready) FirebaseAuth.getInstance().currentUser?.email else null

    private fun items(uid: String) =
        FirebaseFirestore.getInstance().collection("users").document(uid).collection("items")

    /** Calls [onItems] with a JSON array of all items, now and after every change. */
    fun listen(onItems: (json: String, fromCache: Boolean) -> Unit, onError: (String) -> Unit) {
        stop()
        val uid = uid() ?: return
        listener = items(uid).addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null) {
                onError(err.message ?: "errore")
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            val arr = JSONArray()
            for (doc in snap.documents) {
                val data = doc.getString("data") ?: continue
                try {
                    arr.put(JSONObject(data))
                } catch (_: Exception) {
                }
            }
            onItems(arr.toString(), snap.metadata.isFromCache)
        }
    }

    fun stop() {
        listener?.remove()
        listener = null
    }

    fun put(id: String, json: String) {
        val uid = uid() ?: return
        items(uid).document(safeId(id)).set(mapOf("data" to json, "updatedAt" to FieldValue.serverTimestamp()))
    }

    fun delete(id: String) {
        val uid = uid() ?: return
        items(uid).document(safeId(id)).delete()
    }

    /** Uploads many items at once (first sign-in), in batches of 400. */
    fun putAll(json: String) {
        val uid = uid() ?: return
        val arr = try { JSONArray(json) } catch (_: Exception) { return }
        val db = FirebaseFirestore.getInstance()
        var i = 0
        while (i < arr.length()) {
            val batch = db.batch()
            val end = minOf(i + 400, arr.length())
            for (k in i until end) {
                val o = arr.optJSONObject(k) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                batch.set(items(uid).document(safeId(id)), mapOf("data" to o.toString(), "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit()
            i = end
        }
    }

    fun signOut() {
        stop()
        if (ready) FirebaseAuth.getInstance().signOut()
    }

    private fun safeId(id: String) = id.replace("/", "_").take(200)
}
