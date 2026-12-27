package app.kailua.sonda

import android.app.Application
import android.os.SystemClock
import app.kailua.sonda.link.wifiSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import javax.net.SocketFactory

class SondaApp : Application() {

    val session by lazy {
        ProbeSession(CoroutineScope(SupervisorJob() + Dispatchers.Default), SystemClock::elapsedRealtime)
    }

    /** Reemplazable: los tests no tienen un gateway detrás de una WiFi. */
    var sockets: () -> Flow<SocketFactory?> = { wifiSockets(this) }
}
