package com.agon.app.model

import kotlinx.serialization.Serializable

enum class VoucherStatus {
    UNUSED,     // Generated, not yet used
    ACTIVE,     // Currently authenticated and online
    EXPIRED,    // Time or data quota exhausted
    REVOKED,    // Manually disconnected or blocked
    PAUSED      // Temporarily logged off with time remaining
}

@Serializable
data class Voucher(
    val id: Long = 0,
    val code: String,
    val profileName: String = "Default Plan",
    val timeLimitMinutes: Int = 60,         // 0 = unlimited
    val dataLimitMb: Long = 1024,           // 0 = unlimited (in Megabytes)
    val downloadSpeedKbps: Int = 2048,      // 0 = unlimited (e.g. 2048 = 2 Mbps)
    val uploadSpeedKbps: Int = 1024,        // 0 = unlimited (e.g. 1024 = 1 Mbps)
    val simultaneousDevices: Int = 1,
    val status: VoucherStatus = VoucherStatus.UNUSED,
    val createdTimestamp: Long = System.currentTimeMillis(),
    val activatedTimestamp: Long? = null,
    val expiryTimestamp: Long? = null,
    val usedBytesDown: Long = 0L,
    val usedBytesUp: Long = 0L,
    val usedTimeSeconds: Long = 0L,
    val boundIp: String? = null,
    val boundMac: String? = null,
    val customerNotes: String = ""
) {
    val totalUsedBytes: Long
        get() = usedBytesDown + usedBytesUp

    val dataLimitBytes: Long
        get() = if (dataLimitMb > 0) dataLimitMb * 1024L * 1024L else 0L

    val usedDataMbExact: Double
        get() = totalUsedBytes / (1024.0 * 1024.0)

    val remainingDataBytes: Long?
        get() {
            if (dataLimitMb <= 0) return null
            val rem = dataLimitBytes - totalUsedBytes
            return if (rem > 0) rem else 0L
        }

    val remainingTimeSeconds: Long?
        get() {
            if (timeLimitMinutes <= 0) return null
            val totalSeconds = timeLimitMinutes * 60L
            val rem = totalSeconds - usedTimeSeconds
            return if (rem > 0) rem else 0L
        }

    val remainingDataMb: Long?
        get() {
            val remBytes = remainingDataBytes ?: return null
            return remBytes / (1024L * 1024L)
        }

    val usagePercent: Int
        get() {
            val timePct = if (timeLimitMinutes > 0) {
                ((usedTimeSeconds * 100L) / (timeLimitMinutes * 60L)).toInt().coerceIn(0, 100)
            } else 0
            val dataPct = if (dataLimitMb > 0) {
                ((totalUsedBytes * 100L) / dataLimitBytes).toInt().coerceIn(0, 100)
            } else 0
            return maxOf(timePct, dataPct)
        }

    val expirationReason: String?
        get() = when {
            status == VoucherStatus.REVOKED -> "تم إيقاف القسيمة من الإدارة"
            timeLimitMinutes > 0 && usedTimeSeconds >= timeLimitMinutes * 60L -> "انتهى الوقت المسموح"
            dataLimitMb > 0 && totalUsedBytes >= dataLimitBytes -> "انتهى رصيد البيانات"
            expiryTimestamp != null && System.currentTimeMillis() >= expiryTimestamp -> "انتهت صلاحية القسيمة"
            status == VoucherStatus.EXPIRED -> "منتهية الصلاحية"
            else -> null
        }

    val isExpired: Boolean
        get() = isExpiredAt(System.currentTimeMillis())

    fun isExpiredAt(nowMs: Long): Boolean {
        if (status == VoucherStatus.EXPIRED || status == VoucherStatus.REVOKED) return true
        if (timeLimitMinutes > 0 && usedTimeSeconds >= timeLimitMinutes * 60L) return true
        if (dataLimitMb > 0 && totalUsedBytes >= dataLimitBytes) return true
        if (expiryTimestamp != null && nowMs >= expiryTimestamp) return true
        return false
    }
}
