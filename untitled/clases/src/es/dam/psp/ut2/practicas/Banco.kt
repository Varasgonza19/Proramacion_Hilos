package es.dam.psp.ut2.practicas

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.measureTime

/**
 * Práctica 2 · Banco concurrente. Código de partida: sigue los TODO (letras del enunciado).
 *
 * Apuntes UT-2, apartados 5 (condición de carrera), 6.1 (synchronized y ReentrantLock) y
 * 6.2 (interbloqueo y volcado de hilos).
 * Ejecutar: ▶ junto a `main`. Muestra el total inicial, el final y el tiempo. Si haces una
 * función por versión, elige cuál usar con un argumento del programa
 * (Run > Edit Configurations > Program arguments) y léelo en `main(args: Array<String>)`.
 *
 * 10 cuentas con 1000 € cada una. 8 hilos hacen transferencias aleatorias entre ellas.
 * El dinero total (10 000 €) debe mantenerse siempre: las transferencias solo lo mueven.
 * Sigue los apartados del enunciado: este código tiene un defecto de concurrencia a propósito.
 */

class Cuenta(val id: Int, var saldo: Long) {
    val lock = ReentrantLock()
}

class Banco(nCuentas: Int, saldoInicial: Long) {
    val cuentas = List(nCuentas) { Cuenta(it, saldoInicial) }

    /** Apartado a: SIN PROTEGER (sufre condición de carrera). */
    fun transferirSinProteger(origen: Cuenta, destino: Cuenta, cantidad: Long) {
        if (origen.saldo >= cantidad) {
            origen.saldo -= cantidad
            destino.saldo += cantidad
        }
    }

    /** Apartado b: synchronized(origen) { synchronized(destino) } -> provoca interbloqueo. */
    fun transferirDeadlock(origen: Cuenta, destino: Cuenta, cantidad: Long) {
        synchronized(origen) {
            synchronized(destino) {
                if (origen.saldo >= cantidad) {
                    origen.saldo -= cantidad
                    destino.saldo += cantidad
                }
            }
        }
    }

    /** Apartado c: orden fijo por menor id (rompe la espera circular). */
    fun transferirOrdenFijo(origen: Cuenta, destino: Cuenta, cantidad: Long) {
        if (origen === destino) return
        val (primera, segunda) = if (origen.id < destino.id) origen to destino else destino to origen
        synchronized(primera) {
            synchronized(segunda) {
                if (origen.saldo >= cantidad) {
                    origen.saldo -= cantidad
                    destino.saldo += cantidad
                }
            }
        }
    }

    /** Apartado d: ReentrantLock con lock() en origen y tryLock() en destino. */
    fun transferirTryLock(origen: Cuenta, destino: Cuenta, cantidad: Long) {
        if (origen === destino) return
        while (true) {
            origen.lock.lock()
            var destinoBloqueado = false
            try {
                destinoBloqueado = destino.lock.tryLock()
                if (destinoBloqueado) {
                    if (origen.saldo >= cantidad) {
                        origen.saldo -= cantidad
                        destino.saldo += cantidad
                    }
                    return
                }
            } finally {
                if (destinoBloqueado) destino.lock.unlock()
                origen.lock.unlock()
            }
            Thread.onSpinWait()
        }
    }

    fun total(): Long = cuentas.sumOf { it.saldo }
}

const val HILOS_BANCO = 8
const val OPERACIONES = 200_000

fun ejecutarSimulacion(nombre: String, transferir: (Banco, Cuenta, Cuenta, Long) -> Unit): Duration {
    val banco = Banco(10, 1000)
    println("--- $nombre ---")
    println("Total inicial: ${banco.total()} €")

    val tiempo = measureTime {
        List(HILOS_BANCO) {
            thread(name = "banco-$it") {
                repeat(OPERACIONES) {
                    val o = banco.cuentas.random()
                    var d = banco.cuentas.random()
                    while (d === o) d = banco.cuentas.random()   // origen y destino distintos
                    transferir(banco, o, d, Random.nextLong(1, 50))
                }
            }
        }.forEach { it.join() }
    }

    println("Total final:   ${banco.total()} €   (tiempo: $tiempo)")
    return tiempo
}

fun main(args: Array<String>) {
    when (args.firstOrNull()?.lowercase()) {
        "a", "sin-proteger" -> {
            repeat(3) { i ->
                ejecutarSimulacion("Sin proteger (ejecución ${i + 1})") { b, o, d, c ->
                    b.transferirSinProteger(o, d, c)
                }
            }
        }
        "b", "deadlock" -> {
            ejecutarSimulacion("Deadlock (synchronized origen -> destino)") { b, o, d, c ->
                b.transferirDeadlock(o, d, c)
            }
        }
        "c", "orden-fijo" -> {
            ejecutarSimulacion("Orden fijo (menor id primero)") { b, o, d, c ->
                b.transferirOrdenFijo(o, d, c)
            }
        }
        "d", "trylock" -> {
            ejecutarSimulacion("ReentrantLock (lock + tryLock)") { b, o, d, c ->
                b.transferirTryLock(o, d, c)
            }
        }
        else -> {
            val tSinProteger = ejecutarSimulacion("a) Sin proteger") { b, o, d, c ->
                b.transferirSinProteger(o, d, c)
            }
            val tOrdenFijo = ejecutarSimulacion("c) Orden fijo (synchronized)") { b, o, d, c ->
                b.transferirOrdenFijo(o, d, c)
            }
            val tTryLock = ejecutarSimulacion("d) ReentrantLock (tryLock)") { b, o, d, c ->
                b.transferirTryLock(o, d, c)
            }

            println("\n=== Comparativa (apartado e) ===")
            println("Sin proteger:  $tSinProteger")
            println("Orden fijo:    $tOrdenFijo")
            println("tryLock:       $tTryLock")
        }
    }
}
