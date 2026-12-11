// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

package org.citra.citra_emu.features.settings.ui

import android.app.Dialog
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.IOException
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.features.settings.model.FloatSetting
import org.citra.citra_emu.features.settings.model.StringSetting
import org.citra.citra_emu.features.settings.utils.SettingsFile

class PostProcessingShaderEditor : DialogFragment() {
    companion object {
        const val TAG = "PostProcessingShaderEditor"
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val density = context.resources.displayMetrics.density
        val padding = (16 * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val shaderEditor = EditText(context).apply {
            typeface = Typeface.MONOSPACE
            setHorizontallyScrolling(true)
            minLines = 12
            maxLines = 24
            isSingleLine = false
            textSize = 12f
            setText(loadSavedShader(context))
        }
        root.addView(shaderEditor)

        val loadDefault = Button(context).apply {
            text = "Load Default Cinematic Shader"
            setOnClickListener {
                try {
                    shaderEditor.setText(
                        context.assets.open("cinematic_default.glsl")
                            .bufferedReader()
                            .use { it.readText() }
                    )
                } catch (e: Throwable) {
                    Toast.makeText(context, "Could not load default shader: ${e.message}", Toast.LENGTH_LONG)
                        .show()
                }
            }
        }
        root.addView(loadDefault)

        val sliderValues = mutableMapOf<String, Float>()
        val sliders = listOf(
            "uniform_slot_0" to "Exposure",
            "uniform_slot_1" to "Saturation",
            "uniform_slot_2" to "Vignette",
            "uniform_slot_3" to "CAS Sharpness"
        )

        sliders.forEach { (key, label) ->
            val initialValue = when (key) {
                "uniform_slot_0" -> FloatSetting.SHADER_UNIFORM_SLOT_0.float
                "uniform_slot_1" -> FloatSetting.SHADER_UNIFORM_SLOT_1.float
                "uniform_slot_2" -> FloatSetting.SHADER_UNIFORM_SLOT_2.float
                else -> FloatSetting.SHADER_UNIFORM_SLOT_3.float
            }
            sliderValues[key] = initialValue

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val valueView = TextView(context).apply {
                text = String.format(java.util.Locale.US, "%.1f", initialValue)
                width = (72 * density).toInt()
            }
            val seekBar = SeekBar(context).apply {
                max = 40
                progress = ((initialValue.coerceIn(-2f, 2f) + 2f) * 10f).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val value = (progress - 20) / 10f
                        sliderValues[key] = value
                        valueView.text = String.format(java.util.Locale.US, "%.1f", value)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            row.addView(TextView(context).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(
                    (120 * density).toInt(),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
            row.addView(seekBar)
            row.addView(valueView)
            root.addView(row)
        }

        val saveButton = Button(context).apply {
            text = "Save Shader & Apply"
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(root)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Post-Processing Shader Editor")
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        saveButton.setOnClickListener {
            try {
                val shaderDirectory = File(NativeLibrary.getUserDirectory(), "shaders")
                if (!shaderDirectory.isDirectory && !shaderDirectory.mkdirs()) {
                    throw IOException("Could not create shader directory")
                }
                val shaderFile = File(shaderDirectory, "cinematic_default.glsl")
                shaderFile.writeText(shaderEditor.text.toString(), Charsets.UTF_8)

                FloatSetting.SHADER_UNIFORM_SLOT_0.float = sliderValues.getValue("uniform_slot_0")
                FloatSetting.SHADER_UNIFORM_SLOT_1.float = sliderValues.getValue("uniform_slot_1")
                FloatSetting.SHADER_UNIFORM_SLOT_2.float = sliderValues.getValue("uniform_slot_2")
                FloatSetting.SHADER_UNIFORM_SLOT_3.float = sliderValues.getValue("uniform_slot_3")
                StringSetting.POST_PROCESSING_SHADER.string = "cinematic_default"

                val settingsSaved = SettingsFile.saveDekuiSettings(
                    listOf(
                        FloatSetting.SHADER_UNIFORM_SLOT_0,
                        FloatSetting.SHADER_UNIFORM_SLOT_1,
                        FloatSetting.SHADER_UNIFORM_SLOT_2,
                        FloatSetting.SHADER_UNIFORM_SLOT_3,
                        StringSetting.POST_PROCESSING_SHADER
                    )
                )
                if (!settingsSaved) {
                    throw IOException("Could not save shader settings")
                }

                NativeLibrary.reloadSettings()
                Toast.makeText(context, "Shader saved and applied", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            } catch (e: Throwable) {
                Toast.makeText(context, "Shader apply failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        root.addView(saveButton)

        return dialog
    }

    private fun loadSavedShader(context: android.content.Context): String {
        return try {
            val shaderFile = File(NativeLibrary.getUserDirectory(), "shaders/cinematic_default.glsl")
            if (shaderFile.isFile) {
                shaderFile.readText(Charsets.UTF_8)
            } else {
                context.assets.open("cinematic_default.glsl").bufferedReader().use { it.readText() }
            }
        } catch (_: Exception) {
            ""
        }
    }
}
