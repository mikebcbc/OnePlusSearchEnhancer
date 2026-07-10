package com.rio.opluslauncher.ui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import com.highcapable.yukihookapi.YukiHookAPI

/**
 * Module status and configuration page.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val active = YukiHookAPI.Status.isModuleActive

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }

        // Status Text
        val statusTv = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
            text = if (active) {
                setTextColor(Color.parseColor("#2E7D32"))
                "✓ Module is active"
            } else {
                setTextColor(Color.parseColor("#C62828"))
                "✗ Module not active\n(Please enable in LSPosed)"
            }
        }
        rootLayout.addView(statusTv)

        if (!active) {
            setContentView(rootLayout)
            return
        }

        // Configuration Section
        val configTitle = TextView(this).apply {
            text = "Pull-down Redirection"
            textSize = 16f
            setTextColor(Color.BLACK)
            setPadding(0, 24, 0, 16)
        }
        rootLayout.addView(configTitle)

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

        val rbDrawer = RadioButton(this).apply {
            text = "System Search (Drawer Mode)"
            id = View.generateViewId()
        }
        val rbCustom = RadioButton(this).apply {
            text = "Custom App (Package Name)"
            id = View.generateViewId()
        }

        radioGroup.addView(rbDrawer)
        radioGroup.addView(rbCustom)
        rootLayout.addView(radioGroup)

        val etPackage = EditText(this).apply {
            hint = "e.g. com.google.android.googlequicksearchbox"
            visibility = View.GONE
        }
        rootLayout.addView(etPackage)

        // Read configuration
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        val currentType = sp.getString("redirect_type", "drawer")
        val currentPackage = sp.getString("custom_package", "")

        if (currentType == "custom") {
            rbCustom.isChecked = true
            etPackage.visibility = View.VISIBLE
        } else {
            rbDrawer.isChecked = true
        }
        etPackage.setText(currentPackage)

        // Listen for changes
        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            val type = if (checkedId == rbCustom.id) "custom" else "drawer"
            sp.edit().putString("redirect_type", type).apply()
            etPackage.visibility = if (type == "custom") View.VISIBLE else View.GONE
        }

        etPackage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                sp.edit().putString("custom_package", s.toString().trim()).apply()
            }
        })

        val noteTv = TextView(this).apply {
            text = "\nNote: You may need to restart the launcher for changes to take effect."
            textSize = 12f
            setTextColor(Color.GRAY)
        }
        rootLayout.addView(noteTv)

        val scrollView = ScrollView(this).apply {
            addView(rootLayout)
        }
        setContentView(scrollView)
    }
}
