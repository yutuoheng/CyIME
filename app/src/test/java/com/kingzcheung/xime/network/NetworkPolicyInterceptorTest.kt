package com.kingzcheung.xime.network

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.*
import org.junit.Test

class NetworkPolicyInterceptorTest {
    @Test fun `DNS permission failure reaches onFailure without escaping the dispatcher`() {
        val denied = SecurityException("Permission denied (missing INTERNET permission?)")
        val dnsCalls = AtomicInteger()
        val result = enqueue(
            OkHttpClient.Builder()
                .addInterceptor(NetworkPolicyInterceptor { true })
                .dns(Dns { dnsCalls.incrementAndGet(); throw denied }),
        )

        assertEquals(1, dnsCalls.get())
        assertEquals(1, result.callbackCount)
        assertNull(result.body)
        assertTrue("Uncaught worker failures: ${result.uncaught}", result.uncaught.isEmpty())
        assertTrue(result.failure is NetworkDisabledException)
        assertSame(denied, result.failure?.cause)
    }

    @Test fun `offline policy prevents DNS even if INTERNET is granted`() {
        assertBlockedBeforeDns(offline = true, hasInternetPermission = true)
    }

    @Test fun `missing permission prevents DNS in an online build`() {
        assertBlockedBeforeDns(offline = false, hasInternetPermission = false)
    }

    @Test fun `allowed requests still complete through the network`() {
        val serverFailure = AtomicReference<Throwable>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5_000
            val worker = thread(isDaemon = true, name = "network-policy-http") {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 5_000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) { /* Read request headers. */ }
                        socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
                                .toByteArray(Charsets.US_ASCII),
                        )
                    }
                } catch (error: Throwable) {
                    serverFailure.set(error)
                }
            }
            try {
                val result = enqueue(
                    OkHttpClient.Builder()
                        .addInterceptor(NetworkPolicyInterceptor {
                            AppNetworkPolicy.isAllowed(offline = false, hasInternetPermission = true)
                        })
                        .dns(Dns { listOf(InetAddress.getLoopbackAddress()) }),
                    "http://network-policy.test:${server.localPort}/",
                )
                assertNull(result.failure)
                assertEquals(1, result.callbackCount)
                assertEquals("ok", result.body)
                assertTrue("Uncaught worker failures: ${result.uncaught}", result.uncaught.isEmpty())
            } finally {
                server.close()
                worker.join(5_000)
            }
            assertFalse("HTTP server did not finish", worker.isAlive)
            assertNull(serverFailure.get())
        }
    }

    private fun assertBlockedBeforeDns(offline: Boolean, hasInternetPermission: Boolean) {
        val dnsCalls = AtomicInteger()
        val result = enqueue(
            OkHttpClient.Builder()
                .addInterceptor(NetworkPolicyInterceptor {
                    AppNetworkPolicy.isAllowed(offline, hasInternetPermission)
                })
                .dns(Dns { dnsCalls.incrementAndGet(); throw AssertionError("DNS must not run") }),
        )

        assertEquals(0, dnsCalls.get())
        assertEquals(1, result.callbackCount)
        assertTrue(result.failure is NetworkDisabledException)
        assertNull(result.body)
        assertTrue("Uncaught worker failures: ${result.uncaught}", result.uncaught.isEmpty())
    }

    private data class AsyncResult(
        val failure: IOException?,
        val body: String?,
        val callbackCount: Int,
        val uncaught: List<Throwable>,
    )

    private fun enqueue(
        builder: OkHttpClient.Builder,
        url: String = "http://network-policy.test/",
    ): AsyncResult {
        val uncaught = ConcurrentLinkedQueue<Throwable>()
        val workers = ConcurrentLinkedQueue<Thread>()
        val executor = Executors.newCachedThreadPool { task ->
            Thread(task, "network-policy-dispatcher").apply {
                isDaemon = true
                uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error -> uncaught.add(error) }
                workers.add(this)
            }
        }
        val client = builder
            .dispatcher(Dispatcher(executor))
            .proxy(Proxy.NO_PROXY)
            .retryOnConnectionFailure(false)
            .callTimeout(3, TimeUnit.SECONDS)
            .build()
        val delivered = CountDownLatch(1)
        val callbackCount = AtomicInteger()
        val failure = AtomicReference<IOException>()
        val body = AtomicReference<String>()
        try {
            client.newCall(Request.Builder().url(url).build()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    failure.set(e)
                    callbackCount.incrementAndGet()
                    delivered.countDown()
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { body.set(it.body.string()) }
                        callbackCount.incrementAndGet()
                    } finally {
                        delivered.countDown()
                    }
                }
            })
            assertTrue("No callback received", delivered.await(5, TimeUnit.SECONDS))
        } finally {
            client.dispatcher.cancelAll()
            executor.shutdown()
            assertTrue("Dispatcher did not finish", executor.awaitTermination(5, TimeUnit.SECONDS))
            // A callback latch alone misses OkHttp's subsequent rethrow. awaitTermination can also
            // precede Thread's uncaught handler, so join the workers before checking the outcome.
            workers.forEach { worker ->
                worker.join(5_000)
                assertFalse("Dispatcher thread did not finish", worker.isAlive)
            }
            client.connectionPool.evictAll()
        }
        return AsyncResult(failure.get(), body.get(), callbackCount.get(), uncaught.toList())
    }
}
