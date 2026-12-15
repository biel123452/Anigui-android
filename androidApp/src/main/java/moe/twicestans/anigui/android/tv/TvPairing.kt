package moe.twicestans.anigui.android.tv

import android.content.Context
import android.os.SystemClock
import moe.twicestans.anigui.android.data.DebridTokenStore
import moe.twicestans.anigui.android.data.TorrentioConfig
import moe.twicestans.lumetela.preview.TvPairWire
import org.json.JSONObject

internal object TvPairing {
    private data class Offer(val session: String, val code: String, val deadline: Long, val credentials: JSONObject)
    private var pending: Offer? = null

    @Synchronized fun offer(session: String, rawSession: String?, torrentio: String?): String {
        require(rawSession == null || rawSession.length <= 20_000)
        val config = torrentio?.takeIf { TorrentioConfig.parse(it) != null }
        require(rawSession != null || config != null) { "Autorize o Acervo ou configure o Torrentio antes de parear." }
        val code = TvPairWire.secret()
        pending = Offer(session, code, SystemClock.elapsedRealtime() + 300_000,
            JSONObject().put("acervo", rawSession).put("torrentio", config))
        return code
    }

    @Synchronized fun cancel(session: String) {
        if (pending?.session == session) pending = null
    }

    @Synchronized fun claim(context: Context, session: String, proof: String): String? {
        val offer = pending ?: return null
        if (SystemClock.elapsedRealtime() > offer.deadline) { pending = null; return null }
        if (offer.session != session || proof.length != 43 ||
            !TvPairWire.matches(TvPairWire.proof(offer.code, session), proof)) return null
        val deviceKey = TvPairWire.secret()
        val reply = TvPairWire.seal(offer.code, "pair/$session", offer.credentials.put("deviceKey", deviceKey).toString())
        DebridTokenStore(context).saveTvKey(deviceKey)
        pending = null
        return reply
    }
}
