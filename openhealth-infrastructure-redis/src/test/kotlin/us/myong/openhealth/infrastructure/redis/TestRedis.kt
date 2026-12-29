package us.myong.openhealth.infrastructure.redis

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit

object TestRedis {
    fun run(block: (String) -> Unit) {
        val port = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val process = ProcessBuilder(System.getenv("REDIS_TEST_SERVER"), "--bind", "127.0.0.1",
            "--port", port.toString(), "--save", "", "--appendonly", "no")
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        try {
            for (attempt in 1..100) {
                check(process.isAlive)
                if (runCatching { Socket("127.0.0.1", port).close() }.isSuccess) {
                    check(process.isAlive)
                    return block("redis://127.0.0.1:$port")
                }
                Thread.sleep(20)
            }
            error("Disposable Redis failed to start")
        } finally {
            process.destroy()
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        }
    }
}
