package com.example.m3uplayer.update

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.content.res.ColorStateList
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()

    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var apk by remember { mutableStateOf<File?>(null) }
    var waitingPermission by remember { mutableStateOf(false) }

    fun install(file: File) {
        try {
            UpdateInstaller.install(context, file)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "No se pudo abrir el instalador",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                waitingPermission) {

                waitingPermission = false

                if (UpdateInstaller.hasPermission(context)) {
                    apk?.let { install(it) }
                } else {
                    Toast.makeText(
                        context,
                        "Permiso de instalacion no concedido",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        lifecycle.addObserver(observer)

        onDispose {
            lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        update = UpdateManager.check(context)
    }

    DisposableEffect(update) {
        val info = update

        var dialog: AlertDialog? = null
        var downloading: AlertDialog? = null

        if (info != null) {
            dialog = AlertDialog.Builder(context)
                .setTitle("ZORRILLO TV - Nueva version")
                .setMessage(
                    "Version ${info.versionName}\n\n" +
                    info.notes
                )
                .setNegativeButton("Mas tarde") { _, _ -> }
                .setPositiveButton("Actualizar ahora") { _, _ ->

                    val layout = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(40, 30, 40, 30)
                    }

                    val label = TextView(context).apply {
                        text = "Descargando actualizacion..."
                    }

                    val progress = ProgressBar(
                        context,
                        null,
                        android.R.attr.progressBarStyleHorizontal
                    ).apply {
                        max = 100
                        progressTintList =
                            ColorStateList.valueOf(Color.RED)
                    }

                    layout.addView(label)
                    layout.addView(progress)

                    downloading = AlertDialog.Builder(context)
                        .setTitle("Actualizando Zorrillo TV")
                        .setView(layout)
                        .setCancelable(false)
                        .create()

                    downloading?.show()

                    scope.launch {
                        try {
                            val file = UpdateManager.download(
                                context,
                                info
                            ) { percent ->
                                progress.progress = percent
                                label.text = "Descargando: $percent%"
                            }

                            apk = file
                            downloading?.dismiss()

                            if (UpdateInstaller.hasPermission(context)) {
                                install(file)
                            } else {
                                waitingPermission = true
                                UpdateInstaller.requestPermission(context)
                            }

                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            waitingPermission = false
                            downloading?.dismiss()

                            AlertDialog.Builder(context)
                                .setTitle("Actualizacion no completada")
                                .setMessage(
                                    e.message ?: "Intenta nuevamente"
                                )
                                .setPositiveButton("Aceptar", null)
                                .show()
                        }
                    }
                }
                .create()

            dialog.show()
        }

        onDispose {
            dialog?.dismiss()
            downloading?.dismiss()
        }
    }
}
