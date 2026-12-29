package com.agon.app.server

import com.agon.app.model.AdminCredentials
import com.agon.app.model.BlockedClientRecord
import com.agon.app.model.ClientRestriction
import com.agon.app.model.ClientSession
import com.agon.app.model.ClientStatus
import com.agon.app.model.LoginCustomization
import com.agon.app.model.PortalConfig
import com.agon.app.model.RestrictionType
import com.agon.app.model.Voucher
import com.agon.app.model.VoucherProfile
import com.agon.app.model.VoucherStatus
import com.agon.app.server.AdminV4Templates.esc
import com.agon.app.server.AdminV4Templates.formatBytes
import com.agon.app.server.AdminV4Templates.urlEncode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Arabic RTL V4 management views mirroring Vouchers, Profiles, Clients, Restrictions,
 * Appearance, and Smart Settings screens of the native Android app.
 */
object AdminManagementTemplates {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun statusPillClass(status: VoucherStatus): String = when (status) {
        VoucherStatus.UNUSED -> "pill-unused"
        VoucherStatus.ACTIVE -> "pill-active"
        VoucherStatus.EXPIRED -> "pill-expired"
        VoucherStatus.REVOKED -> "pill-revoked"
        VoucherStatus.PAUSED -> "pill-paused"
    }

    fun voucherStatusAr(status: VoucherStatus): String = when (status) {
        VoucherStatus.UNUSED -> "غير مستخدمة"
        VoucherStatus.ACTIVE -> "نشطة"
        VoucherStatus.EXPIRED -> "منتهية"
        VoucherStatus.REVOKED -> "ملغاة"
        VoucherStatus.PAUSED -> "موقوفة"
    }

    private fun statusLabel(status: ClientStatus): Pair<String, String> = when (status) {
        ClientStatus.ONLINE -> "متصل" to "pill-active"
        ClientStatus.UNAUTHORIZED -> "بانتظار الدخول" to "pill-paused"
        ClientStatus.BLOCKED -> "محظور" to "pill-revoked"
        ClientStatus.EXPIRED -> "منتهي" to "pill-expired"
        ClientStatus.PAUSED -> "موقوف" to "pill-paused"
        ClientStatus.OFFLINE -> "غير نشط" to "pill-unused"
    }

    private fun typeLabel(type: RestrictionType): String = when (type) {
        RestrictionType.DOMAIN -> "موقع / نطاق"
        RestrictionType.KEYWORD -> "كلمة مفتاحية"
        RestrictionType.IP -> "عنوان IP"
        RestrictionType.CIDR -> "نطاق CIDR"
        RestrictionType.PORT -> "منفذ"
    }

    fun renderVouchersContent(
        vouchers: List<Voucher>,
        profiles: List<VoucherProfile>,
        message: String?
    ): String {
        val messageHtml = if (!message.isNullOrBlank()) """<div class="alert alert-success">${esc(message)}</div>""" else ""
        val profileOptions = profiles.joinToString("\n") { p ->
            """<option value="${esc(p.id)}" data-time="${p.timeLimitMinutes}" data-data="${p.dataLimitMb}" data-down="${p.downloadSpeedKbps}" data-up="${p.uploadSpeedKbps}">${esc(p.name)}</option>"""
        }

        val rows = vouchers.joinToString("\n") { v ->
            val pct = v.usagePercent.toInt().coerceIn(0, 100)
            val barColor = when {
                pct >= 90 -> "#ef4444"
                pct >= 70 -> "#f59e0b"
                else -> "#10b981"
            }
            val dataText = if (v.dataLimitMb > 0) {
                "${formatBytes(v.totalUsedBytes)} / ${v.dataLimitMb} MB"
            } else {
                "${formatBytes(v.totalUsedBytes)} / ∞"
            }
            val timeText = if (v.timeLimitMinutes > 0) {
                "${v.usedTimeSeconds / 60}د / ${v.timeLimitMinutes}د"
            } else {
                "${v.usedTimeSeconds / 60}د / ∞"
            }
            val codeEnc = urlEncode(v.code)
            val expReason = if (!v.expirationReason.isNullOrBlank() && v.status == VoucherStatus.EXPIRED) {
                """<br><small style="color:#f87171">${esc(v.expirationReason)}</small>"""
            } else ""
            """
            <tr data-search="${esc("${v.code} ${v.profileName} ${v.boundIp.orEmpty()} ${voucherStatusAr(v.status)}")}">
                <td class="mono"><b>${esc(v.code)}</b></td>
                <td>${esc(v.profileName)}</td>
                <td><span class="pill ${statusPillClass(v.status)}">${voucherStatusAr(v.status)}</span>$expReason</td>
                <td class="mono" style="font-size:12px">$timeText</td>
                <td style="min-width:155px">
                    <div class="progress-bar" style="margin-bottom:4px"><div class="progress-fill" style="width:$pct%;background:$barColor"></div></div>
                    <small class="mono" dir="ltr">$dataText</small>
                </td>
                <td class="mono" dir="ltr">${esc(v.boundIp ?: "-")}</td>
                <td>
                    <div class="row-actions">
                        <a class="btn btn-outline btn-sm" href="/admin/vouchers/edit?code=$codeEnc">تعديل</a>
                        <form class="inline" method="POST" action="/admin/vouchers/extend">
                            <input type="hidden" name="code" value="${esc(v.code)}">
                            <input type="hidden" name="minutes" value="60">
                            <button class="btn btn-success btn-sm" type="submit">+1س</button>
                        </form>
                        <form class="inline" method="POST" action="/admin/vouchers/extend">
                            <input type="hidden" name="code" value="${esc(v.code)}">
                            <input type="hidden" name="mb" value="1024">
                            <button class="btn btn-success btn-sm" type="submit">+1GB</button>
                        </form>
                        <form class="inline" method="POST" action="/admin/vouchers/revoke" onsubmit="return confirm('إلغاء القسيمة وفصل الجهاز فوراً؟')">
                            <input type="hidden" name="code" value="${esc(v.code)}">
                            <button class="btn btn-danger btn-sm" type="submit">إلغاء</button>
                        </form>
                        <form class="inline" method="POST" action="/admin/vouchers/delete" onsubmit="return confirm('حذف القسيمة نهائياً؟')">
                            <input type="hidden" name="id" value="${v.id}">
                            <button class="btn btn-danger btn-sm" type="submit">حذف</button>
                        </form>
                    </div>
                </td>
            </tr>
            """.trimIndent()
        }

        val tableOrEmpty = if (vouchers.isEmpty()) {
            """<div class="empty-state">لا توجد قسائم بعد. أنشئ قسيمة مخصصة أو ولّد دفعة من النماذج بالأعلى.</div>"""
        } else {
            """
            <div style="overflow-x:auto">
            <table id="vouchersTable">
                <thead><tr><th>الرمز</th><th>الباقة</th><th>الحالة</th><th>الوقت</th><th>الاستهلاك / الحد</th><th>IP المرتبط</th><th>الإجراءات</th></tr></thead>
                <tbody>$rows</tbody>
            </table>
            </div>
            """.trimIndent()
        }

        return """
            $messageHtml
            <div class="grid grid-2">
                <div class="card">
                    <div class="section-title">إنشاء قسيمة مخصصة</div>
                    <form method="POST" action="/admin/vouchers/create">
                        <label>رمز القسيمة</label>
                        <input type="text" name="code" dir="ltr" placeholder="مثال: MT-CUSTOM-01" required>
                        <label>الباقة</label>
                        <select name="profileId" id="createProfileSelect" onchange="fillCreateFromProfile()">$profileOptions</select>
                        <div class="field-row">
                            <div><label>حد الوقت (دقائق، 0=غير محدود)</label><input type="number" name="timeLimitMinutes" id="createTime" value="60" min="0"></div>
                            <div><label>حد البيانات (MB، 0=غير محدود)</label><input type="number" name="dataLimitMb" id="createData" value="1024" min="0"></div>
                        </div>
                        <div class="field-row">
                            <div><label>سرعة التنزيل (Kbps)</label><input type="number" name="downloadSpeedKbps" id="createDown" value="2048" min="0"></div>
                            <div><label>سرعة الرفع (Kbps)</label><input type="number" name="uploadSpeedKbps" id="createUp" value="1024" min="0"></div>
                        </div>
                        <label>ملاحظات</label>
                        <textarea name="customerNotes" rows="2" placeholder="اختياري"></textarea>
                        <button type="submit" class="btn btn-primary">إنشاء القسيمة</button>
                    </form>
                </div>

                <div class="card">
                    <div class="section-title">توليد دفعة قسائم</div>
                    <form method="POST" action="/admin/vouchers/batch">
                        <label>الباقة</label>
                        <select name="profileId">$profileOptions</select>
                        <div class="field-row">
                            <div><label>عدد القسائم</label><input type="number" name="count" value="10" min="1" max="500"></div>
                            <div><label>البادئة</label><input type="text" name="prefix" dir="ltr" value="MT-"></div>
                        </div>
                        <label>ملاحظات الدفعة</label>
                        <input type="text" name="notes" placeholder="مثال: كروت اليوم">
                        <button type="submit" class="btn btn-primary">توليد الدفعة</button>
                    </form>
                    <div style="margin-top:14px;display:flex;gap:8px;flex-wrap:wrap">
                        <button type="button" class="btn btn-outline btn-sm" onclick="window.print()">🖨 طباعة القائمة</button>
                        <form method="POST" action="/admin/vouchers/deleteall" class="inline" onsubmit="return confirm('حذف جميع القسائم نهائياً؟')">
                            <button type="submit" class="btn btn-danger btn-sm">حذف الكل</button>
                        </form>
                    </div>
                </div>
            </div>

            <div class="card" style="margin-top:16px">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">جميع القسائم (${vouchers.size})</div>
                    <input type="text" id="voucherFilter" oninput="filterVouchers()" placeholder="ابحث بالرمز أو الباقة أو IP..." style="max-width:260px;margin:0;padding:7px 10px;font-size:12px">
                </div>
                $tableOrEmpty
            </div>

            <script>
                function fillCreateFromProfile() {
                    var sel = document.getElementById('createProfileSelect');
                    if (!sel || sel.selectedIndex < 0) return;
                    var opt = sel.options[sel.selectedIndex];
                    document.getElementById('createTime').value = opt.getAttribute('data-time');
                    document.getElementById('createData').value = opt.getAttribute('data-data');
                    document.getElementById('createDown').value = opt.getAttribute('data-down');
                    document.getElementById('createUp').value = opt.getAttribute('data-up');
                }
                function filterVouchers() {
                    var q = (document.getElementById('voucherFilter').value || '').toLowerCase();
                    var rows = document.querySelectorAll('#vouchersTable tbody tr');
                    for (var i = 0; i < rows.length; i++) {
                        var t = (rows[i].getAttribute('data-search') || '').toLowerCase();
                        rows[i].style.display = t.indexOf(q) >= 0 ? '' : 'none';
                    }
                }
            </script>
        """.trimIndent()
    }

    fun renderVoucherEditContent(voucher: Voucher, profiles: List<VoucherProfile>): String {
        val profileOptions = profiles.joinToString("\n") { p ->
            val selected = if (p.name == voucher.profileName) "selected" else ""
            """<option value="${esc(p.name)}" $selected>${esc(p.name)}</option>"""
        }
        val statusOptions = VoucherStatus.values().joinToString("\n") { s ->
            val selected = if (s == voucher.status) "selected" else ""
            """<option value="${s.name}" $selected>${voucherStatusAr(s)}</option>"""
        }
        val pct = voucher.usagePercent.toInt().coerceIn(0, 100)

        return """
            <div class="toolbar">
                <div class="section-title" style="margin-bottom:0">تعديل القسيمة — <span class="mono">${esc(voucher.code)}</span></div>
                <a class="btn btn-outline btn-sm" href="/admin/vouchers">→ العودة للقسائم</a>
            </div>
            <div class="grid grid-2">
                <div class="card">
                    <div class="section-title">الإعدادات الكاملة</div>
                    <form method="POST" action="/admin/vouchers/edit">
                        <input type="hidden" name="code" value="${esc(voucher.code)}">
                        <label>الباقة</label>
                        <select name="profileName">$profileOptions</select>
                        <div class="field-row">
                            <div><label>حد الوقت (دقائق، 0=غير محدود)</label><input type="number" name="timeLimitMinutes" value="${voucher.timeLimitMinutes}" min="0"></div>
                            <div><label>حد البيانات (MB، 0=غير محدود)</label><input type="number" name="dataLimitMb" value="${voucher.dataLimitMb}" min="0"></div>
                        </div>
                        <div class="field-row">
                            <div><label>سرعة التنزيل (Kbps)</label><input type="number" name="downloadSpeedKbps" value="${voucher.downloadSpeedKbps}" min="0"></div>
                            <div><label>سرعة الرفع (Kbps)</label><input type="number" name="uploadSpeedKbps" value="${voucher.uploadSpeedKbps}" min="0"></div>
                        </div>
                        <div class="field-row">
                            <div><label>الأجهزة المتزامنة</label><input type="number" name="simultaneousDevices" value="${voucher.simultaneousDevices}" min="1"></div>
                            <div><label>الحالة</label><select name="status">$statusOptions</select></div>
                        </div>
                        <label>ملاحظات العميل</label>
                        <textarea name="customerNotes" rows="3">${esc(voucher.customerNotes)}</textarea>
                        <button type="submit" class="btn btn-primary">حفظ التغييرات</button>
                    </form>
                </div>

                <div class="card">
                    <div class="section-title">تفاصيل الاستهلاك</div>
                    <table>
                        <tr><td>الحالة</td><td><span class="pill ${statusPillClass(voucher.status)}">${voucherStatusAr(voucher.status)}</span></td></tr>
                        <tr><td>IP المرتبط</td><td class="mono" dir="ltr">${esc(voucher.boundIp ?: "-")}</td></tr>
                        <tr><td>MAC المرتبط</td><td class="mono" dir="ltr">${esc(voucher.boundMac ?: "-")}</td></tr>
                        <tr><td>البيانات المستهلكة</td><td>
                            <div class="progress-wrap">
                                <div class="progress-bar"><div class="progress-fill" style="width:$pct%;background:#00A3E0"></div></div>
                                <span class="mono" dir="ltr">${formatBytes(voucher.totalUsedBytes)} ($pct%)</span>
                            </div>
                        </td></tr>
                        <tr><td>الوقت المستهلك</td><td class="mono">${voucher.usedTimeSeconds / 60} دقيقة</td></tr>
                        <tr><td>تاريخ الإنشاء</td><td class="mono">${dateFormat.format(Date(voucher.createdTimestamp))}</td></tr>
                        ${if (!voucher.expirationReason.isNullOrBlank()) "<tr><td>سبب الانتهاء</td><td style=\"color:#f87171\">${esc(voucher.expirationReason)}</td></tr>" else ""}
                    </table>

                    <div class="section-title" style="margin-top:16px">تمديد سريع</div>
                    <form method="POST" action="/admin/vouchers/extend">
                        <input type="hidden" name="code" value="${esc(voucher.code)}">
                        <label>إضافة دقائق</label>
                        <input type="number" name="minutes" value="60" min="1">
                        <button type="submit" class="btn btn-success">إضافة وقت</button>
                    </form>
                    <div style="height:10px"></div>
                    <form method="POST" action="/admin/vouchers/extend">
                        <input type="hidden" name="code" value="${esc(voucher.code)}">
                        <label>إضافة بيانات (MB)</label>
                        <input type="number" name="mb" value="1024" min="1">
                        <button type="submit" class="btn btn-success">إضافة بيانات</button>
                    </form>
                    <div style="height:14px"></div>
                    <form method="POST" action="/admin/vouchers/revoke" onsubmit="return confirm('إلغاء القسيمة وفصل الجهاز فوراً؟')">
                        <input type="hidden" name="code" value="${esc(voucher.code)}">
                        <button type="submit" class="btn btn-danger" style="width:100%">إلغاء وفصل الجهاز الآن</button>
                    </form>
                </div>
            </div>
        """.trimIndent()
    }

    fun renderProfilesContent(profiles: List<VoucherProfile>, editing: VoucherProfile?): String {
        val rows = profiles.joinToString("\n") { p ->
            val idEnc = urlEncode(p.id)
            """
            <tr>
                <td><b>${esc(p.name)}</b></td>
                <td>${esc(p.priceDisplay)}</td>
                <td class="mono">${if (p.timeLimitMinutes > 0) "${p.timeLimitMinutes}د" else "∞"}</td>
                <td class="mono">${if (p.dataLimitMb > 0) "${p.dataLimitMb} MB" else "∞"}</td>
                <td class="mono" dir="ltr">${p.downloadSpeedKbps / 1024}M / ${p.uploadSpeedKbps / 1024}M</td>
                <td>
                    <div class="row-actions">
                        <a class="btn btn-outline btn-sm" href="/admin/profiles?edit=$idEnc">تعديل</a>
                        <form class="inline" method="POST" action="/admin/profiles/delete" onsubmit="return confirm('حذف هذه الباقة؟')">
                            <input type="hidden" name="profileId" value="${esc(p.id)}">
                            <button class="btn btn-danger btn-sm" type="submit">حذف</button>
                        </form>
                    </div>
                </td>
            </tr>
            """.trimIndent()
        }
        val formTitle = if (editing != null) "تعديل الباقة: ${esc(editing.name)}" else "إنشاء باقة جديدة"
        val idField = if (editing != null) """<input type="hidden" name="id" value="${esc(editing.id)}">""" else ""

        return """
            <div class="grid grid-2">
                <div class="card">
                    <div class="section-title">$formTitle</div>
                    <form method="POST" action="/admin/profiles/save">
                        $idField
                        <label>اسم الباقة</label>
                        <input type="text" name="name" value="${esc(editing?.name ?: "")}" required>
                        <div class="field-row">
                            <div><label>حد الوقت (دقائق، 0=غير محدود)</label><input type="number" name="timeLimitMinutes" value="${editing?.timeLimitMinutes ?: 60}" min="0"></div>
                            <div><label>حد البيانات (MB، 0=غير محدود)</label><input type="number" name="dataLimitMb" value="${editing?.dataLimitMb ?: 1024}" min="0"></div>
                        </div>
                        <div class="field-row">
                            <div><label>سرعة التنزيل (Kbps)</label><input type="number" name="downloadSpeedKbps" value="${editing?.downloadSpeedKbps ?: 2048}" min="0"></div>
                            <div><label>سرعة الرفع (Kbps)</label><input type="number" name="uploadSpeedKbps" value="${editing?.uploadSpeedKbps ?: 1024}" min="0"></div>
                        </div>
                        <label>السعر المعروض</label>
                        <input type="text" name="priceDisplay" value="${esc(editing?.priceDisplay ?: "مجاني")}">
                        <label>الوصف</label>
                        <textarea name="description" rows="2">${esc(editing?.description ?: "")}</textarea>
                        <button type="submit" class="btn btn-primary">${if (editing != null) "حفظ التغييرات" else "إضافة الباقة"}</button>
                        ${if (editing != null) """<a class="btn btn-outline" href="/admin/profiles" style="margin-inline-start:8px">إلغاء</a>""" else ""}
                    </form>
                </div>

                <div class="card">
                    <div class="section-title">جميع الباقات (${profiles.size})</div>
                    <div style="overflow-x:auto">
                        <table>
                            <tr><th>الاسم</th><th>السعر</th><th>الوقت</th><th>البيانات</th><th>السرعة</th><th>الإجراءات</th></tr>
                            $rows
                        </table>
                    </div>
                </div>
            </div>
        """.trimIndent()
    }

    fun renderClientsContent(
        sessions: List<ClientSession>,
        statuses: Map<String, ClientStatus>,
        blockedRecords: List<BlockedClientRecord>,
        restrictions: List<ClientRestriction>,
        profiles: List<VoucherProfile>,
        vouchersByCode: Map<String, Voucher>
    ): String {
        val profileOptions = profiles.joinToString("\n") { p ->
            """<option value="${esc(p.id)}">${esc(p.name)} (${p.timeLimitMinutes}د / ${p.dataLimitMb}MB)</option>"""
        }
        val rows = sessions.joinToString("\n") { c ->
            val st = statuses[c.ipAddress] ?: ClientStatus.UNAUTHORIZED
            val (label, pill) = statusLabel(st)
            val blockInfo = blockedRecords.firstOrNull { it.ip == c.ipAddress }
            val rCount = restrictions.count { it.clientKey == c.ipAddress && it.enabled }
            val ipEnc = urlEncode(c.ipAddress)
            val down = "%.1f".format(Locale.US, c.currentRateDownKbps)
            val up = "%.1f".format(Locale.US, c.currentRateUpKbps)
            val v = c.voucherCode?.let { vouchersByCode[it] }
            val quotaHtml = if (v != null) {
                val pct = v.usagePercent.toInt().coerceIn(0, 100)
                val remData = v.remainingDataBytes?.let { "متبقي ${formatBytes(it)}" } ?: "بيانات ∞"
                val remTime = v.remainingTimeSeconds?.let { "متبقي ${it / 60}د" } ?: "وقت ∞"
                val col = if (pct >= 90) "#ef4444" else if (pct >= 70) "#f59e0b" else "#10b981"
                """
                <div class="progress-bar" style="margin:4px 0"><div class="progress-fill" style="width:$pct%;background:$col"></div></div>
                <small style="color:var(--text-muted)">${esc(v.code)} • $remData • $remTime</small>
                """.trimIndent()
            } else {
                """<small style="color:var(--text-muted)">${esc(c.voucherCode ?: "بدون قسيمة")}</small>"""
            }
            val blockReasonHtml = if (blockInfo != null) {
                """<br><small style="color:#f87171">${esc(blockInfo.reason)}</small>"""
            } else ""
            """
            <tr>
                <td><b>${esc(c.displayName)}</b><br><small style="color:var(--text-muted)">${esc(c.vendor.ifBlank { "جهاز غير معروف" })}</small></td>
                <td class="mono" dir="ltr">${esc(c.ipAddress)}</td>
                <td class="mono" style="font-size:11px" dir="ltr">${esc(c.macAddress.ifBlank { "-" })}</td>
                <td><span class="pill $pill">$label</span>$blockReasonHtml</td>
                <td class="mono" dir="ltr">⬇ $down / ⬆ $up Kbps<br><small style="color:var(--text-muted)">الحد: ${if (c.speedLimitDownKbps > 0) "${c.speedLimitDownKbps}" else "∞"} / ${if (c.speedLimitUpKbps > 0) "${c.speedLimitUpKbps}" else "∞"}</small></td>
                <td style="min-width:170px">${formatBytes(c.totalBytes)}<br>$quotaHtml</td>
                <td>
                    <form class="inline" method="POST" action="/admin/clients/speed">
                        <input type="hidden" name="ip" value="${esc(c.ipAddress)}">
                        <input type="number" name="downKbps" value="${c.speedLimitDownKbps}" min="0" style="width:74px;padding:5px;font-size:11px;margin:0" title="سرعة التنزيل Kbps">
                        <input type="number" name="upKbps" value="${c.speedLimitUpKbps}" min="0" style="width:74px;padding:5px;font-size:11px;margin:0" title="سرعة الرفع Kbps">
                        <button class="btn btn-outline btn-sm" type="submit">تطبيق</button>
                    </form>
                </td>
                <td>
                    <div class="row-actions">
                        <a class="btn btn-outline btn-sm" href="/admin/clients/restrictions?ip=$ipEnc">القيود ($rCount)</a>
                        ${if (blockInfo != null) """
                        <form class="inline" method="POST" action="/admin/clients/unblock"><input type="hidden" name="ip" value="${esc(c.ipAddress)}"><button class="btn btn-success btn-sm" type="submit">إلغاء الحظر</button></form>
                        """ else """
                        <form class="inline" method="POST" action="/admin/clients/block"><input type="hidden" name="ip" value="${esc(c.ipAddress)}"><button class="btn btn-danger btn-sm" type="submit">حظر</button></form>
                        <form class="inline" method="POST" action="/admin/clients/kick" onsubmit="return confirm('فصل هذا الجهاز الآن؟')"><input type="hidden" name="ip" value="${esc(c.ipAddress)}"><button class="btn btn-outline btn-sm" type="submit">فصل</button></form>
                        """}
                    </div>
                </td>
            </tr>
            """.trimIndent()
        }

        val blockedRows = blockedRecords.joinToString("\n") { b ->
            val s = sessions.firstOrNull { it.ipAddress == b.ip }
            """
            <tr>
                <td><b>${esc(b.name.ifBlank { s?.displayName ?: "جهاز محظور" })}</b></td>
                <td class="mono" dir="ltr">${esc(b.ip)}</td>
                <td class="mono" dir="ltr">${esc(b.mac.ifBlank { s?.macAddress ?: "-" })}</td>
                <td>${esc(b.reason)}</td>
                <td class="mono">${if (s != null) formatBytes(s.totalBytes) else "-"}</td>
                <td><form class="inline" method="POST" action="/admin/clients/unblock"><input type="hidden" name="ip" value="${esc(b.ip)}"><button class="btn btn-success btn-sm" type="submit">إلغاء الحظر</button></form></td>
            </tr>
            """.trimIndent()
        }

        return """
            <div class="card">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">الأجهزة والعملاء (${sessions.size})</div>
                    <a class="btn btn-outline btn-sm" href="/admin/clients/restrictions?ip=*">القيود العامة (*)</a>
                </div>
                ${if (sessions.isEmpty()) """<div class="empty-state">لا توجد أجهزة متصلة حالياً.</div>""" else """
                <div style="overflow-x:auto"><table>
                    <tr><th>الجهاز</th><th>IP</th><th>MAC</th><th>الحالة</th><th>السرعة / الحد</th><th>الاستهلاك والحصة المتبقية</th><th>تحديد السرعة</th><th>الإجراءات</th></tr>
                    $rows
                </table></div>"""}
            </div>

            <div class="card" style="margin-top:16px">
                <div class="section-title">الأجهزة المحظورة (${blockedRecords.size})</div>
                ${if (blockedRecords.isEmpty()) """<div class="empty-state" style="padding:22px">لا توجد أجهزة محظورة.</div>""" else """
                <div style="overflow-x:auto"><table>
                    <tr><th>الاسم</th><th>IP</th><th>MAC</th><th>السبب</th><th>الاستهلاك</th><th>الإجراء</th></tr>
                    $blockedRows
                </table></div>"""}
            </div>

            <div class="card" style="margin-top:16px">
                <div class="section-title">منح وصول يدوي لجهاز مع سرعة مخصصة</div>
                <form method="POST" action="/admin/clients/authorize">
                    <div class="field-row">
                        <div><label>عنوان IP</label><input type="text" name="ip" dir="ltr" placeholder="192.168.43.25" required></div>
                        <div><label>MAC (اختياري)</label><input type="text" name="mac" dir="ltr" placeholder="AA:BB:CC:DD:EE:FF"></div>
                    </div>
                    <div class="field-row">
                        <div><label>الباقة</label><select name="profileId">$profileOptions</select></div>
                        <div><label>السرعة (تنزيل / رفع Kbps)</label>
                            <div class="field-row">
                                <input type="number" name="downKbps" value="4096" min="0" placeholder="تنزيل">
                                <input type="number" name="upKbps" value="2048" min="0" placeholder="رفع">
                            </div>
                        </div>
                    </div>
                    <button type="submit" class="btn btn-primary">تفويض الجهاز الآن</button>
                </form>
            </div>
        """.trimIndent()
    }

    fun renderRestrictionsContent(clientKey: String, restrictions: List<ClientRestriction>): String {
        val rows = restrictions.joinToString("\n") { r ->
            """
            <tr>
                <td>${typeLabel(r.type)}</td>
                <td class="mono" dir="ltr">${esc(r.target)}</td>
                <td><span class="pill ${if (r.enabled) "pill-active" else "pill-unused"}">${if (r.enabled) "مفعّل" else "معطّل"}</span></td>
                <td>${esc(r.note)}</td>
                <td>
                    <div class="row-actions">
                        <form class="inline" method="POST" action="/admin/clients/restrictions/toggle">
                            <input type="hidden" name="clientKey" value="${esc(clientKey)}"><input type="hidden" name="id" value="${esc(r.id)}">
                            <button class="btn btn-outline btn-sm" type="submit">تبديل</button>
                        </form>
                        <form class="inline" method="POST" action="/admin/clients/restrictions/delete" onsubmit="return confirm('حذف هذا القيد؟')">
                            <input type="hidden" name="clientKey" value="${esc(clientKey)}"><input type="hidden" name="id" value="${esc(r.id)}">
                            <button class="btn btn-danger btn-sm" type="submit">حذف</button>
                        </form>
                    </div>
                </td>
            </tr>
            """.trimIndent()
        }
        return """
            <div class="card">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">قيود العميل: <span class="mono" dir="ltr">${esc(clientKey.ifBlank { "*" })}</span></div>
                    <a class="btn btn-outline btn-sm" href="/admin/clients">→ العودة للعملاء</a>
                </div>
                <p class="hint">قيود المواقع والكلمات المفتاحية تُطبّق عبر DNS مخصص لكل جهاز، وقيود IP / CIDR / المنافذ عبر الجدار الناري. استخدم <code>*</code> للتطبيق على جميع الأجهزة.</p>
                ${if (restrictions.isEmpty()) """<div class="empty-state">لا توجد قيود مضافة.</div>""" else """
                <div style="overflow-x:auto"><table><tr><th>النوع</th><th>الهدف</th><th>الحالة</th><th>ملاحظة</th><th>الإجراء</th></tr>$rows</table></div>"""}
            </div>
            <div class="card" style="margin-top:16px">
                <div class="section-title">إضافة قيد جديد</div>
                <form method="POST" action="/admin/clients/restrictions/add">
                    <div class="field-row">
                        <div><label>العميل (IP أو MAC أو *)</label><input type="text" name="clientKey" dir="ltr" value="${esc(clientKey)}" required></div>
                        <div><label>نوع القيد</label><select name="type">
                            <option value="DOMAIN">موقع / نطاق</option>
                            <option value="KEYWORD">كلمة مفتاحية</option>
                            <option value="IP">عنوان IP</option>
                            <option value="CIDR">نطاق CIDR</option>
                            <option value="PORT">منفذ</option>
                        </select></div>
                    </div>
                    <div class="field-row">
                        <div><label>الهدف</label><input type="text" name="target" dir="ltr" placeholder="example.com أو 1.1.1.1" required></div>
                        <div><label>ملاحظة</label><input type="text" name="note" placeholder="اختياري"></div>
                    </div>
                    <button type="submit" class="btn btn-primary">إضافة القيد</button>
                </form>
            </div>
        """.trimIndent()
    }

    fun renderAppearanceContent(c: LoginCustomization, message: String?): String {
        val msgHtml = if (!message.isNullOrBlank()) """<div class="alert alert-success">تم حفظ تخصيص الصفحة بنجاح</div>""" else ""
        fun checked(v: Boolean) = if (v) "checked" else ""
        fun selected(v: Boolean) = if (v) "selected" else ""
        return """
            $msgHtml
            <div class="card">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">تخصيص صفحة تسجيل الدخول للعملاء</div>
                    <a class="btn btn-outline btn-sm" href="/admin/preview/login" target="_blank">👁 معاينة مباشرة</a>
                </div>
                <p class="hint">
                    المتغيرات المتاحة داخل HTML المخصص:
                    <code class="mono" dir="ltr">{{TITLE}} {{COMPANY}} {{WELCOME}} {{CLIENT_IP}} {{GATEWAY}} {{ERROR}} {{ERROR_BLOCK}} {{LOGO_BLOCK}} {{ANNOUNCEMENT_BLOCK}} {{CLIENT_INFO_BLOCK}} {{FOOTER_BLOCK}} {{BUTTON_TEXT}} {{PLACEHOLDER}} {{ACTION_URL}} {{PRIMARY}} {{SECONDARY}} {{BG}} {{SURFACE}} {{TEXT}} {{MUTED}} {{RADIUS}} {{DIR}} {{FONT}} {{CUSTOM_CSS}} {{CUSTOM_JS}}</code>
                </p>
                <form method="POST" action="/admin/appearance/save">
                    <div class="field-row">
                        <div><label>عنوان الصفحة</label><input type="text" name="title" value="${esc(c.title)}"></div>
                        <div><label>اسم الجهة / الشبكة</label><input type="text" name="companyName" value="${esc(c.companyName)}"></div>
                    </div>
                    <label>نص الترحيب</label><textarea name="welcomeMessage" rows="2">${esc(c.welcomeMessage)}</textarea>
                    <div class="field-row">
                        <div><label>نص زر الاتصال</label><input type="text" name="buttonText" value="${esc(c.buttonText)}"></div>
                        <div><label>نص حقل القسيمة</label><input type="text" name="codePlaceholder" value="${esc(c.codePlaceholder)}"></div>
                    </div>
                    <div class="field-row">
                        <div><label>حرف الشعار</label><input type="text" name="logoText" value="${esc(c.logoText)}" maxlength="3"></div>
                        <div><label>اتجاه الصفحة</label><select name="direction">
                            <option value="rtl" ${selected(c.direction != "ltr")}>من اليمين إلى اليسار (عربي)</option>
                            <option value="ltr" ${selected(c.direction == "ltr")}>من اليسار إلى اليمين</option>
                        </select></div>
                    </div>
                    <label>إعلان علوي (اختياري)</label><input type="text" name="announcementText" value="${esc(c.announcementText)}">
                    <label>نص التذييل</label><input type="text" name="footerText" value="${esc(c.footerText)}">
                    <div class="section-title" style="margin-top:16px">الألوان والخط</div>
                    <div class="field-row">
                        <div><label>اللون الأساسي</label><input type="color" name="primaryColor" value="${esc(c.primaryColor)}" style="height:40px;padding:3px"></div>
                        <div><label>اللون الثانوي</label><input type="color" name="secondaryColor" value="${esc(c.secondaryColor)}" style="height:40px;padding:3px"></div>
                    </div>
                    <div class="field-row">
                        <div><label>لون الخلفية</label><input type="color" name="backgroundColor" value="${esc(c.backgroundColor)}" style="height:40px;padding:3px"></div>
                        <div><label>لون اللوحة</label><input type="color" name="surfaceColor" value="${esc(c.surfaceColor)}" style="height:40px;padding:3px"></div>
                    </div>
                    <div class="field-row">
                        <div><label>لون النص</label><input type="color" name="textColor" value="${esc(c.textColor)}" style="height:40px;padding:3px"></div>
                        <div><label>لون النص الثانوي</label><input type="color" name="mutedColor" value="${esc(c.mutedColor)}" style="height:40px;padding:3px"></div>
                    </div>
                    <div class="field-row">
                        <div><label>استدارة الحواف (px)</label><input type="number" name="borderRadius" value="${c.borderRadius}" min="0" max="40"></div>
                        <div><label>عائلة الخط</label><input type="text" name="fontFamily" value="${esc(c.fontFamily)}"></div>
                    </div>
                    <div class="switch-row"><span>إظهار الشعار</span><input type="checkbox" name="showLogo" ${checked(c.showLogo)}></div>
                    <div class="switch-row"><span>إظهار معلومات العميل (IP / البوابة)</span><input type="checkbox" name="showClientInfo" ${checked(c.showClientInfo)}></div>
                    <div class="switch-row"><span>إظهار التذييل</span><input type="checkbox" name="showFooter" ${checked(c.showFooter)}></div>

                    <div class="section-title" style="margin-top:16px">محرر الكود الكامل (HTML / CSS / JS)</div>
                    <div class="switch-row"><span>استخدام كود HTML المخصص بالكامل</span><input type="checkbox" name="useCustomHtml" ${checked(c.useCustomHtml)}></div>
                    <label>كود HTML</label>
                    <textarea name="customHtml" rows="12" spellcheck="false" style="font-family:monospace;direction:ltr;text-align:left;font-size:12px">${esc(c.customHtml)}</textarea>
                    <label>CSS إضافي</label>
                    <textarea name="customCss" rows="5" spellcheck="false" style="font-family:monospace;direction:ltr;text-align:left;font-size:12px">${esc(c.customCss)}</textarea>
                    <label>JavaScript إضافي</label>
                    <textarea name="customJs" rows="4" spellcheck="false" style="font-family:monospace;direction:ltr;text-align:left;font-size:12px">${esc(c.customJs)}</textarea>
                    <div style="margin-top:10px;display:flex;gap:8px;flex-wrap:wrap">
                        <button type="submit" class="btn btn-primary">حفظ التخصيص</button>
                        <a class="btn btn-outline" href="/admin/preview/login" target="_blank">معاينة مباشرة</a>
                    </div>
                </form>
                <form method="POST" action="/admin/appearance/reset" style="margin-top:14px" onsubmit="return confirm('استعادة التصميم الافتراضي؟')">
                    <button type="submit" class="btn btn-danger btn-sm">استعادة التصميم الافتراضي</button>
                </form>
            </div>
        """.trimIndent()
    }

    fun renderSettingsContent(
        config: PortalConfig,
        credentials: AdminCredentials,
        powerSave: Boolean,
        message: String?
    ): String {
        val messageHtml = if (!message.isNullOrBlank()) """<div class="alert alert-success">${esc(message)}</div>""" else ""
        fun checked(v: Boolean) = if (v) "checked" else ""
        return """
            $messageHtml
            <div class="card" style="margin-bottom:16px">
                <div class="toolbar" style="margin-bottom:0">
                    <div>
                        <div class="section-title" style="margin-bottom:4px">إجراءات ذكية فورية</div>
                        <div class="hint" style="margin:0">تحكم بنفس خصائص الإعداد التلقائي والإصلاح الذاتي الموجودة داخل التطبيق</div>
                    </div>
                    <div class="row-actions">
                        <form method="POST" action="/admin/portal/smart-setup" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/settings">
                            <button type="submit" class="btn btn-primary">✨ إعداد تلقائي ذكي</button>
                        </form>
                        <form method="POST" action="/admin/portal/heal" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/settings">
                            <button type="submit" class="btn btn-success">🛠 فحص وإصلاح ذاتي</button>
                        </form>
                    </div>
                </div>
            </div>

            <form method="POST" action="/admin/settings/save">
                <div class="grid grid-2">
                    <div class="card">
                        <div class="section-title">الحماية الذكية ومكافحة تجاوز الدخول (V4)</div>
                        <div class="switch-row">
                            <div><b>وضع HTTPS الذكي (إصلاح تحذير غير آمن)</b><div class="sub-hint">يرفض 443 لغير المسجلين بـ TCP-RST بدلاً من شهادة وهمية</div></div>
                            <input type="checkbox" name="smartHttpsMode" ${checked(config.smartHttpsMode)}>
                        </div>
                        <div class="switch-row">
                            <div><b>حماية IPv6 (ip6tables)</b><div class="sub-hint">منع الهواتف الحديثة من تجاوز البوابة عبر IPv6</div></div>
                            <input type="checkbox" name="enableIpv6Guard" ${checked(config.enableIpv6Guard)}>
                        </div>
                        <div class="switch-row">
                            <div><b>حظر QUIC (UDP 443) و DoT (TCP 853)</b><div class="sub-hint">منع الوصول للإنترنت عبر HTTP/3 قبل تسجيل الدخول</div></div>
                            <input type="checkbox" name="blockQuicAndDot" ${checked(config.blockQuicAndDot)}>
                        </div>
                        <div class="switch-row">
                            <div><b>ربط صارم IP + MAC</b><div class="sub-hint">منع انتحال عنوان IP بعد تسجيل الدخول</div></div>
                            <input type="checkbox" name="strictMacBinding" ${checked(config.strictMacBinding)}>
                        </div>
                        <div class="switch-row">
                            <div><b>حجب فوري لغير المصرح لهم</b><div class="sub-hint">إسقاط جميع حزم العملاء غير المسجلين أو المنتهي رصيدهم</div></div>
                            <input type="checkbox" name="enableAutoDropUnauth" ${checked(config.enableAutoDropUnauth)}>
                        </div>
                    </div>

                    <div class="card">
                        <div class="section-title">العمل المستمر والإصلاح الذاتي</div>
                        <div class="switch-row">
                            <div><b>الإصلاح الذاتي التلقائي (Watchdog)</b><div class="sub-hint">يراقب الخادم والقواعد والعدادات ويعيد بناءها عند أي خلل</div></div>
                            <input type="checkbox" name="enableAutoHeal" ${checked(config.enableAutoHeal)}>
                        </div>
                        <div class="switch-row">
                            <div><b>التشغيل التلقائي عند الإقلاع / إغلاق التطبيق</b><div class="sub-hint">يستمر النظام بالعمل وحساب الاستهلاك بالخلفية</div></div>
                            <input type="checkbox" name="autoStartOnBoot" ${checked(config.autoStartOnBoot)}>
                        </div>
                        <div class="switch-row">
                            <div><b>تفعيل NAT Masquerade تلقائياً</b><div class="sub-hint">يضمن تمرير الإنترنت للعملاء المسجلين عبر واجهة الإنترنت</div></div>
                            <input type="checkbox" name="enableNatMasquerade" ${checked(config.enableNatMasquerade)}>
                        </div>
                        <div class="switch-row">
                            <div><b>توفير البطارية والحرارة</b><div class="sub-hint">يقلل وتيرة الفحص لتقليل استهلاك الطاقة</div></div>
                            <input type="checkbox" name="powerSaveMode" ${checked(powerSave)}>
                        </div>
                        <div class="switch-row">
                            <div><b>تقييد السرعة لكل عميل (tc)</b><div class="sub-hint">تطبيق حدود سرعة التنزيل والرفع لكل مستخدم</div></div>
                            <input type="checkbox" name="enableTcThrottling" ${checked(config.enableTcThrottling)}>
                        </div>
                        <div class="switch-row">
                            <div><b>توجيه DNS لبوابة الدخول (dnsmasq)</b><div class="sub-hint">فتح صفحة الدخول تلقائياً عند الاتصال بالشبكة</div></div>
                            <input type="checkbox" name="enableDnsmasqSpoofing" ${checked(config.enableDnsmasqSpoofing)}>
                        </div>
                        <div class="switch-row">
                            <div><b>محاكاة استهلاك (وضع العرض بدون Root)</b><div class="sub-hint">فقط للتجربة على أجهزة بدون Root</div></div>
                            <input type="checkbox" name="simulateTrafficInDemo" ${checked(config.simulateTrafficInDemo)}>
                        </div>
                    </div>
                </div>

                <div class="grid grid-2" style="margin-top:16px">
                    <div class="card">
                        <div class="section-title">إعدادات الشبكة والبوابة</div>
                        <label>عنوان البوابة (Gateway IP)</label>
                        <input type="text" name="gatewayIp" dir="ltr" value="${esc(config.gatewayIp)}">
                        <div class="field-row">
                            <div><label>واجهة الهوتسبوت</label><input type="text" name="hotspotInterface" dir="ltr" value="${esc(config.hotspotInterface)}"></div>
                            <div><label>واجهة الإنترنت (Upstream)</label><input type="text" name="upstreamInterface" dir="ltr" value="${esc(config.upstreamInterface)}"></div>
                        </div>
                        <div class="field-row">
                            <div><label>منفذ الخادم (HTTP)</label><input type="number" name="serverPort" value="${config.serverPort}" min="1" max="65535"></div>
                            <div><label>فاصل فحص الجلسات (ث)</label><input type="number" name="sessionCheckIntervalSeconds" value="${config.sessionCheckIntervalSeconds}" min="3" max="120"></div>
                        </div>
                        <label>فاصل فحص الإصلاح الذاتي Watchdog (ثوانٍ)</label>
                        <input type="number" name="watchdogIntervalSeconds" value="${config.watchdogIntervalSeconds}" min="6" max="120">
                    </div>

                    <div class="card">
                        <div class="section-title">هوية صفحة الدخول</div>
                        <label>عنوان البوابة</label><input type="text" name="portalTitle" value="${esc(config.portalTitle)}">
                        <label>اسم الشبكة / الجهة</label><input type="text" name="companyName" value="${esc(config.companyName)}">
                        <label>رسالة الترحيب</label><textarea name="welcomeMessage" rows="2">${esc(config.welcomeMessage)}</textarea>
                        <label>بيانات الدعم الفني</label><input type="text" name="supportContact" value="${esc(config.supportContact)}">
                    </div>
                </div>

                <div style="margin-top:14px">
                    <button type="submit" class="btn btn-success" style="padding:11px 26px;font-size:14px">💾 حفظ وتطبيق جميع الإعدادات</button>
                </div>
            </form>

            <div class="grid grid-2" style="margin-top:16px">
                <div class="card">
                    <div class="section-title">بيانات دخول لوحة الإدارة (/admin)</div>
                    <form method="POST" action="/admin/settings/credentials">
                        <label>اسم المستخدم</label><input type="text" name="username" value="${esc(credentials.username)}" required autocomplete="username">
                        <label>كلمة المرور الجديدة (اتركها فارغة لعدم التغيير)</label><input type="password" name="password" placeholder="••••••••" autocomplete="new-password">
                        <button type="submit" class="btn btn-primary">تحديث بيانات الإدارة</button>
                    </form>
                </div>
                <div class="card">
                    <div class="section-title">روابط الوصول المباشرة</div>
                    <table>
                        <tr><td>صفحة دخول العملاء</td><td class="mono" dir="ltr">http://${esc(config.gatewayIp)}:${config.serverPort}/login</td></tr>
                        <tr><td>لوحة التحكم (الويب)</td><td class="mono" dir="ltr">http://${esc(config.gatewayIp)}:${config.serverPort}/admin</td></tr>
                        <tr><td>الشبكة والسيرفر</td><td class="mono" dir="ltr">http://${esc(config.gatewayIp)}:${config.serverPort}/admin/network</td></tr>
                        <tr><td>الطرفية (Root Shell)</td><td class="mono" dir="ltr">http://${esc(config.gatewayIp)}:${config.serverPort}/admin/terminal</td></tr>
                        <tr><td>تخصيص الصفحة</td><td class="mono" dir="ltr">http://${esc(config.gatewayIp)}:${config.serverPort}/admin/appearance</td></tr>
                    </table>
                </div>
            </div>
        """.trimIndent()
    }
}
