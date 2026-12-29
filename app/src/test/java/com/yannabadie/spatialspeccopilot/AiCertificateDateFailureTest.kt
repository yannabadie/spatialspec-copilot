package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.mapNetworkException
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import javax.net.ssl.SSLHandshakeException

class AiCertificateDateFailureTest {

    private val dateLine = "Check the date and time of this device."

    @Test
    fun expiredCertificateShowsDateWarningLine() {
        val failure = mapNetworkException(
            SSLHandshakeException("TLS handshake failed").apply {
                initCause(CertificateExpiredException())
            }
        )
        assertTrue(failure.message.startsWith("Gemini unavailable — service unreachable."))
        assertTrue(failure.message.contains(dateLine))
    }

    @Test
    fun notYetValidCertificateShowsDateWarningLine() {
        val failure = mapNetworkException(
            SSLHandshakeException("TLS handshake failed").apply {
                initCause(CertificateNotYetValidException())
            }
        )
        assertTrue(failure.message.contains(dateLine))
    }

    @Test
    fun nestedCauseChainFindsCertificateDateFailure() {
        val failure = mapNetworkException(
            SSLHandshakeException("TLS handshake failed").apply {
                initCause(RuntimeException("wrapped").apply {
                    initCause(CertificateNotYetValidException())
                })
            }
        )
        assertTrue(failure.message.contains(dateLine))
    }

    @Test
    fun ordinaryTlsFailureKeepsThePlainServiceUnreachableMessage() {
        val failure = mapNetworkException(SSLHandshakeException("TLS handshake failed"))
        assertTrue(failure.message.startsWith("Gemini unavailable — service unreachable."))
        assertFalse(failure.message.contains(dateLine))
    }
}
