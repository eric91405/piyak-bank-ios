package com.minseo.piyakbank

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.CsvExportRequest
import com.minseo.piyakbank.platform.CsvExportResult
import com.minseo.piyakbank.platform.CsvExportViewModel
import com.minseo.piyakbank.platform.ReminderScheduler
import com.minseo.piyakbank.platform.WorkProgressNotifier
import com.minseo.piyakbank.ui.PiyakApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: PiyakViewModel by viewModels()
    internal val csvExports: CsvExportViewModel by viewModels()
    internal val exportRequest = CsvExportRequest()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val permitted = granted && ReminderScheduler.notificationsAvailable(this)
        // As on iPhone a refusal is quiet: the settings show the system permission.
        vm.updateNotifications(permitted)
    }
    private val progress = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // The setting is saved as on only after the system confirms the notification can be shown.
        val permitted = granted && WorkProgressNotifier.available(this)
        vm.updateProgressNotification(permitted)
    }
    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        csvExports.start(uri, exportRequest.kind)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exportRequest.restore(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                csvExports.status.collect { state ->
                    val result = state.result ?: return@collect
                    csvExports.consume(result)
                    // iOS's file exporter says nothing when the file is saved and shows the app's alert when it is not.
                    if (result == CsvExportResult.FAILED) vm.reportFailure("내보내지 못했어요. 저장 위치와 공간을 확인해 주세요.")
                }
            }
        }
        enableEdgeToEdge()
        setContent { PiyakApp(vm, onExport = { kind ->
            // A second export waits for the one being written; the tap does nothing meanwhile.
            if (!csvExports.status.value.writing) {
                val request = exportRequest.select(kind)
                try { exportFile.launch(request.fileName) }
                catch (_: android.content.ActivityNotFoundException) { vm.reportFailure("내보내지 못했어요. 파일 저장 앱을 찾지 못했어요.") }
            }
        }, onRequestNotifications = {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else {
                val permitted = ReminderScheduler.notificationsAvailable(this)
                vm.updateNotifications(permitted)
                if (!permitted) vm.reportFailure("Android 설정에서 삐약뱅크 알림을 허용해 주세요.")
            }
        }, onRequestProgress = {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) progress.launch(Manifest.permission.POST_NOTIFICATIONS)
            else {
                val permitted = WorkProgressNotifier.available(this)
                vm.updateProgressNotification(permitted)
                if (!permitted) vm.reportFailure("Android 설정에서 삐약뱅크의 ‘근무 진행 표시’ 알림을 허용해 주세요.")
            }
        }, onOnboard = { wage ->
            // The running shift shows in the notification shade from the first day. Below Android 13
            // notifications are already allowed; from 13 the setting turns on only once the user grants
            // the permission, through the same result as the settings toggle.
            val asks = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            vm.onboard(wage, progress = !asks && WorkProgressNotifier.available(this))
            if (asks) progress.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) }
    }
    override fun onStart() { super.onStart(); vm.visible(true) }
    override fun onStop() { vm.visible(false); super.onStop() }
    override fun onSaveInstanceState(outState: Bundle) { exportRequest.save(outState); super.onSaveInstanceState(outState) }
}
