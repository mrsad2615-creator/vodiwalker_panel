package com.hadaf.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import com.hadaf.app.data.BackupCrypto
import com.hadaf.app.data.BackupFormat
import com.hadaf.app.data.HistoryStore
import java.io.ByteArrayOutputStream

/** Storage Access Framework export/import. The system picker decides where the file lives. */
class BackupController(private val activity: Activity, private val store: HistoryStore, private val fa: Boolean) {
    private fun t(en: String, persian: String) = if (fa) persian else en
    fun export() {
        activity.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "hadaf-backup.hdf")
        }, EXPORT)
    }
    fun import() {
        activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }, IMPORT)
    }
    fun onResult(request: Int, result: Int, data: Intent?): Boolean {
        if (request != EXPORT && request != IMPORT) return false
        val uri = data?.data
        if (result == Activity.RESULT_OK && uri != null) password(uri, request == EXPORT)
        return true
    }
    private fun password(uri: Uri, exporting: Boolean) {
        val field = EditText(activity).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; hint = t("At least 12 characters", "حداقل ۱۲ نویسه") }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(if (exporting) t("Encrypt backup", "رمزگذاری پشتیبان") else t("Unlock backup", "بازکردن پشتیبان"))
            .setMessage(t("Use a password of at least 12 characters. Losing it makes the backup unreadable.", "رمزی با حداقل ۱۲ نویسه وارد کنید. در صورت فراموشی، فایل قابل بازیابی نیست."))
            .setView(field).setNegativeButton(t("Cancel", "انصراف"), null)
            .setPositiveButton(t("Continue", "ادامه"), null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val password = field.text.toString().toCharArray()
                if (password.size < 12) { password.fill('\u0000'); field.error = t("At least 12 characters", "حداقل ۱۲ نویسه"); return@setOnClickListener }
                field.text.clear(); dialog.dismiss()
                Thread {
                    try {
                        if (exporting) {
                            val encrypted = BackupCrypto.encrypt(BackupFormat.encode(store.all()), password)
                            activity.contentResolver.openOutputStream(uri, "wt")?.use { it.write(encrypted) } ?: error("No output stream")
                            show(t("Backup saved.", "پشتیبان ذخیره شد."))
                        } else {
                            val encrypted = activity.contentResolver.openInputStream(uri)?.use { input ->
                                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                                while (true) {
                                    val read = input.read(buffer); if (read == -1) break
                                    require(out.size() + read <= BackupCrypto.maxBytes)
                                    out.write(buffer, 0, read)
                                }
                                out.toByteArray()
                            } ?: error("No input stream")
                            val entries = BackupFormat.decode(BackupCrypto.decrypt(encrypted, password))
                            activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) preview(entries) }
                        }
                    } catch (_: Exception) {
                        show(t("Backup operation failed. Check the file and password; your existing history was not changed.", "عملیات پشتیبان ناموفق بود. فایل و رمز را بررسی کنید؛ تاریخچه موجود تغییر نکرده است."))
                    } finally { password.fill('\u0000') }
                }.start()
            }
        }
        dialog.show()
    }
    private fun preview(entries: List<HistoryStore.Entry>) {
        AlertDialog.Builder(activity).setTitle(t("Restore preview", "پیش‌نمایش بازیابی"))
            .setMessage(t("Sessions in backup: ${entries.size}. Restore merges records; existing record IDs are skipped. Settings are not included.", "تعداد تمرین‌ها در پشتیبان: ${entries.size}. بازیابی به تاریخچه اضافه می‌کند و موارد تکراری نادیده گرفته می‌شوند. تنظیمات شامل نمی‌شود."))
            .setNegativeButton(t("Cancel", "انصراف"), null)
            .setPositiveButton(t("Restore", "بازیابی")) { _, _ ->
                Thread {
                    try {
                        val count = store.merge(entries)
                        show(t("Restored $count new sessions.", "$count تمرین جدید بازیابی شد."))
                    } catch (_: Exception) { show(t("Restore failed; no changes were saved.", "بازیابی ناموفق بود؛ تغییری ذخیره نشد.")) }
                }.start()
            }.show()
    }
    private fun show(message: String) = activity.runOnUiThread {
        if (!activity.isFinishing && !activity.isDestroyed) AlertDialog.Builder(activity).setMessage(message).setPositiveButton(t("OK", "باشه"), null).show()
    }
    companion object { private const val EXPORT = 4101; private const val IMPORT = 4102 }
}
