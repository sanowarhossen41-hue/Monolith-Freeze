package com.monolith.freeze

import android.content.Context
import android.os.Build
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.PrivateKeyUsageExtension
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random

data class ShellResult(val exitCode: Int, val output: String) {
    val isSuccess: Boolean get() = exitCode == 0
}

class LocalAdbConnectionManager private constructor(context: Context) : AbsAdbConnectionManager() {

    private val privateKeyFile = File(context.filesDir, "monolith_adb_key.pk8")
    private val certFile = File(context.filesDir, "monolith_adb_cert.der")

    private val mPrivateKey: PrivateKey
    private val mCertificate: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val loaded = loadKeyPair()
        if (loaded != null) {
            mPrivateKey = loaded.first
            mCertificate = loaded.second
        } else {
            val created = generateAndSaveKeyPair()
            mPrivateKey = created.first
            mCertificate = created.second
        }
    }

    private fun loadKeyPair(): Pair<PrivateKey, Certificate>? {
        return try {
            if (!privateKeyFile.exists() || !certFile.exists()) return null
            val keyBytes = privateKeyFile.readBytes()
            val kf = KeyFactory.getInstance("RSA")
            val privKey = kf.generatePrivate(PKCS8EncodedKeySpec(keyBytes))
            val cf = CertificateFactory.getInstance("X.509")
            val cert = certFile.inputStream().use { cf.generateCertificate(it) }
            Pair(privKey, cert)
        } catch (_: Throwable) {
            null
        }
    }

    private fun generateAndSaveKeyPair(): Pair<PrivateKey, Certificate> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val pubKey = pair.public
        val privKey = pair.private

        val subject = "CN=MonolithFreeze"
        val algo = "SHA512withRSA"
        val now = Date()
        val expiry = Date(System.currentTimeMillis() + 25L * 365L * 24L * 60L * 60L * 1000L)

        val extensions = CertificateExtensions()
        extensions.set(
            "SubjectKeyIdentifier",
            SubjectKeyIdentifierExtension(KeyIdentifier(pubKey).identifier)
        )
        extensions.set("PrivateKeyUsage", PrivateKeyUsageExtension(now, expiry))

        val x500Name = X500Name(subject)
        val info = X509CertInfo()
        info.set("version", CertificateVersion(2))
        info.set("serialNumber", CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
        info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(algo)))
        info.set("subject", CertificateSubjectName(x500Name))
        info.set("key", CertificateX509Key(pubKey))
        info.set("validity", CertificateValidity(now, expiry))
        info.set("issuer", CertificateIssuerName(x500Name))
        info.set("extensions", extensions)

        val cert = X509CertImpl(info)
        cert.sign(privKey, algo)

        privateKeyFile.writeBytes(privKey.encoded)
        certFile.writeBytes(cert.encoded)
        return Pair(privKey, cert)
    }

    override fun getPrivateKey(): PrivateKey = mPrivateKey
    override fun getCertificate(): Certificate = mCertificate
    override fun getDeviceName(): String = "MonolithFreeze"

    companion object {
        @Volatile
        private var instance: LocalAdbConnectionManager? = null

        fun getInstance(context: Context): LocalAdbConnectionManager {
            return instance ?: synchronized(this) {
                instance ?: LocalAdbConnectionManager(context.applicationContext).also { instance = it }
            }
        }
    }
}

object AdbEngine {

    private val mutex = Mutex()

    fun isConnected(context: Context): Boolean {
        return try {
            LocalAdbConnectionManager.getInstance(context).isConnected
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun pair(context: Context, port: Int, code: String): Result<Boolean> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val mgr = LocalAdbConnectionManager.getInstance(context)
                val ok = mgr.pair("127.0.0.1", port, code.trim())
                Result.success(ok)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    suspend fun autoConnect(context: Context, timeoutMs: Long = 5000L): Result<Boolean> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val mgr = LocalAdbConnectionManager.getInstance(context)
                if (mgr.isConnected) return@withLock Result.success(true)
                val ok = mgr.autoConnect(context.applicationContext, timeoutMs)
                Result.success(ok)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    suspend fun connectPort(context: Context, port: Int): Result<Boolean> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val mgr = LocalAdbConnectionManager.getInstance(context)
                if (mgr.isConnected) {
                    try { mgr.disconnect() } catch (_: Throwable) {}
                }
                val ok = mgr.connect("127.0.0.1", port)
                Result.success(ok)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    private fun runStreamOnce(mgr: LocalAdbConnectionManager, command: String): ShellResult {
        val wrapped = "$command; echo __EC__:\$?"
        val stream = mgr.openStream("shell:$wrapped")
        val sb = StringBuilder()
        stream.use { s ->
            BufferedReader(InputStreamReader(s.openInputStream())).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    sb.append(line).append('\n')
                }
            }
        }
        val raw = sb.toString().trim()
        val markerIdx = raw.lastIndexOf("__EC__:")
        return if (markerIdx >= 0) {
            val codeStr = raw.substring(markerIdx + 7).trim().lineSequence().firstOrNull()?.trim()
            val code = codeStr?.toIntOrNull() ?: 0
            val body = raw.substring(0, markerIdx).trim()
            ShellResult(code, body)
        } else {
            ShellResult(0, raw)
        }
    }

    suspend fun execPackageCmd(context: Context, command: String): ShellResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val mgr = LocalAdbConnectionManager.getInstance(context)
                if (!mgr.isConnected) {
                    val reconnected = try {
                        mgr.autoConnect(context.applicationContext, 4000L)
                    } catch (_: Throwable) {
                        false
                    }
                    if (!reconnected) {
                        return@withLock ShellResult(-1, "Wireless ADB not connected. Turn on Wireless Debugging and tap Connect.")
                    }
                }
                try {
                    runStreamOnce(mgr, command)
                } catch (_: Throwable) {
                    // Stale socket recovery: disconnect, reconnect once, and retry
                    try { mgr.disconnect() } catch (_: Throwable) {}
                    val reconnected = try {
                        mgr.autoConnect(context.applicationContext, 4000L)
                    } catch (_: Throwable) {
                        false
                    }
                    if (!reconnected) {
                        return@withLock ShellResult(-1, "Connection dropped. Turn on Wireless Debugging and tap Connect.")
                    }
                    runStreamOnce(mgr, command)
                }
            } catch (e: Throwable) {
                ShellResult(-1, e.message ?: "ADB command failed")
            }
        }
    }

    suspend fun freezePackage(context: Context, packageName: String): ShellResult {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        return execPackageCmd(context, "am force-stop $safePkg && pm disable-user --user 0 $safePkg")
    }

    suspend fun unfreezePackage(context: Context, packageName: String): ShellResult {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        return execPackageCmd(context, "pm enable $safePkg")
    }

    suspend fun getDisabledPackages(context: Context): Set<String> {
        val res = execPackageCmd(context, "pm list packages -d")
        if (!res.isSuccess) return emptySet()
        return res.output.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .toSet()
    }
}
