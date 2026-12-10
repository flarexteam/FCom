package az.flare.fcom.data

import az.flare.fcom.call.CallManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FComMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        FireRepo.saveToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        when (d["type"]) {
            "msg" -> {
                val conv = d["conv"] ?: return
                val group = d["group"] == "1"
                val from = d["from"].orEmpty()
                ContactPrefs.init(this)
                if (ContactPrefs.isMuted(if (group) conv else from)) return
                val shownTitle = if (group) d["title"].orEmpty() else ContactPrefs.nickname(from) ?: d["title"].orEmpty()
                val shownSender = if (group) d["fromName"].orEmpty() else shownTitle
                Notifier.showMessage(this, conv, group, from, shownTitle, shownSender, d["preview"].orEmpty())
            }

            "call" -> {
                val callId = d["callId"] ?: return
                if (CallManager.isBusy()) {
                    CallManager.declineById(this, callId)
                } else {
                    Notifier.showIncomingCall(this, callId, d["name"].orEmpty(), d["video"] == "1")
                }
            }

            "call_end" -> {
                Notifier.cancelCall(this)
                CallManager.remoteEnded(d["callId"].orEmpty())
            }
        }
    }
}