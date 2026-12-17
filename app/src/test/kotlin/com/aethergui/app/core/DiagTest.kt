package com.aethergui.app.core

import kotlin.test.Test

class DiagTest {
    @Test
    fun dump() {
        println("IR protocols: ${Countries.exitProtocols("IR")}")
        println("DE protocols: ${Countries.exitProtocols("DE")}")
        println("TR protocols: ${Countries.exitProtocols("TR")}")
        println("US protocols: ${Countries.exitProtocols("US")}")
        println("PSIPHON_REGIONS: ${Countries.PSIPHON_REGIONS}")
        println("GOOL reaches NL: ${Countries.methodReaches(Method.GOOL, "NL")}")
        println("GOOL reaches DE: ${Countries.methodReaches(Method.GOOL, "DE")}")
        println("MASQUE reaches US: ${Countries.methodReaches(Method.MASQUE, "US")}")
        println("PSIPHON reaches TR: ${Countries.methodReaches(Method.PSIPHON, "TR")}")
    }
}
