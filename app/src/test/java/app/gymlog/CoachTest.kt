package app.gymlog

import app.gymlog.system.CoachPinMismatch
import app.gymlog.system.coachConnectionMessage
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLProtocolException
import org.junit.Assert.assertEquals
import org.junit.Test

class CoachTest {
    @Test fun `指纹不符即使被包了几层也能认出来`() {
        val handshake = SSLHandshakeException("握手失败").apply {
            initCause(CertificateException("证书检查失败", CoachPinMismatch()))
        }
        assertEquals("证书没对上，请核对自己机器的证书指纹。", coachConnectionMessage(IOException(handshake)))
    }

    @Test fun `断线协议不对和其他证书错误都提示连不上`() {
        val handshake = SSLHandshakeException("握手中断").apply { initCause(EOFException()) }
        val errors = listOf(handshake, SocketException("连接中断"), SSLProtocolException("普通 HTTP"),
            SSLException(CertificateExpiredException()), SSLException("证书没对上"))
        for (error in errors) {
            assertEquals("连不上自己的机器。看看机器是否开着，网络通了再试。", coachConnectionMessage(error))
        }
    }
}
