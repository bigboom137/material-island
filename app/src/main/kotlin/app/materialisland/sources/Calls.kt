package app.materialisland.sources

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.telecom.TelecomManager
import android.util.Log
import app.materialisland.island.NoticeAction.Ends

fun Context.canEndCalls() =
    checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

/**
 * Has Android end the phone call, because on some phones the button in the phone app's notification only
 * opens that app. False when nothing was ended, such as an emergency call or without the permission.
 */
@SuppressLint("MissingPermission") // Lint does not see through canEndCalls.
@Suppress("DEPRECATION") // What replaces it is for apps that take over calls altogether.
fun Context.endCall(which: Ends): Boolean {
    if (!canEndCalls() || !endsTheRightCall(which, getSystemService(AudioManager::class.java).mode)) return false
    return try {
        getSystemService(TelecomManager::class.java)?.endCall() == true
    } catch (e: SecurityException) {
        Log.w("Island", "Not allowed to end the call", e)
        false
    }
}

/** Android picks the call by itself, and would rather end one that is under way than turn down a second one. */
fun endsTheRightCall(which: Ends, audioMode: Int) = when (which) {
    Ends.RINGING -> audioMode == AudioManager.MODE_RINGTONE
    // Then it is an internet call that is under way.
    Ends.ONGOING -> audioMode != AudioManager.MODE_IN_COMMUNICATION
}

/** Whether a button of a call is the one to hang up. Only for apps that do not tell Android which one it is. */
fun saysHangUp(title: String) = title.trim().lowercase() in HANG_UP

private val HANG_UP = setOf(
    "end call", "end", "hang up", "hangup", "disconnect",
    "结束通话", "挂断", "結束通話", "掛斷", "通話終了", "통화 종료",
    "finalizar llamada", "colgar", "raccrocher", "auflegen", "beenden", "termina", "riaggancia", "encerrar", "desligar",
)
