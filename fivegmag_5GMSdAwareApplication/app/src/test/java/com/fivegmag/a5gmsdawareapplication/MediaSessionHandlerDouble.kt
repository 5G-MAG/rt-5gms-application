package com.fivegmag.a5gmsdawareapplication

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerBundleKeys
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes
import com.fivegmag.a5gmsmediastreamhandler.service.MediaSessionHandlerPackage
import org.robolectric.Shadows.shadowOf

/**
 * The Media Session Handler as the application sees it at reference point M6: the Messenger service that the Media Stream Handler library binds to.
 * It records every message that the application sends and sends back the answers and the notification events that the real one would send.
 * The application, the Media Stream Handler library and the Messenger protocol of the common library are the real ones.
 */
class MediaSessionHandlerDouble {
    /** What the application sent: a copy of each message, in the order of arrival */
    val received = ArrayList<Message>()

    /** Called when a message arrives, before the next one: lets a test look at the state of the application at that moment */
    var onReceive: ((Message) -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper()) { msg ->
        received.add(Message.obtain(msg))
        onReceive?.invoke(msg)
        true
    }
    private val messenger = Messenger(handler)

    /** The Messenger of the application, as the Media Session Handler learns it from the first message (REGISTER_CLIENT) */
    val client: Messenger? get() = received.firstOrNull()?.replyTo

    /** Lets the next bind of the application to the Messenger service of the Media Session Handler succeed with this double as the service */
    fun serveBindsOf(application: Application) {
        shadowOf(application).setComponentNameAndServiceForBindService(
            ComponentName(application.packageName, MediaSessionHandlerPackage.SERVICE_CLASS), messenger.binder
        )
    }

    fun messagesOfType(type: Int): List<Message> = received.filter { it.what == type }

    fun lastOfType(type: Int): Message = messagesOfType(type).last()

    fun answer(type: Int, fill: Bundle.() -> Unit) {
        val message = Message.obtain(null, type)
        message.data = Bundle().also(fill)
        client!!.send(message)
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** A notification event of the Media Session Handler (message NOTIFICATION_EVENT of the common library) */
    fun notify(event: String, mediaDeliverySessionIdentifier: String?, fill: Bundle.() -> Unit = {}) = answer(SessionHandlerMessageTypes.NOTIFICATION_EVENT) {
        putString(SessionHandlerBundleKeys.EVENT, event)
        mediaDeliverySessionIdentifier?.let { putString(SessionHandlerBundleKeys.MEDIA_DELIVERY_SESSION_IDENTIFIER, it) }
        fill()
    }
}
