package io.github.alexanderwilhelmsenberg.modular.contacts

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class ContactsSettingsActivity : Activity() {
    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) render()
    }

    private fun render() {
        val granted = canReadContacts()
        val margin = (resources.displayMetrics.density * 24).toInt()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(margin, margin, margin, margin)
            addView(TextView(context).apply { text = "Contacts search"; textSize = 24f })
            addView(TextView(context).apply {
                text = if (granted) "Contact access is enabled. Turn on Contacts in Modular → Settings → Search."
                else "Allow contact access to search names when you submit a query in Contacts."
                textSize = 16f
                setPadding(0, margin / 2, 0, margin)
            })
            if (!granted) addView(Button(context).apply {
                text = "Allow contact access"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 1) }
            })
        })
    }
}

class ViewContactActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val contact = intent.getStringExtra("handoff")?.let(contactHandoffs::take)
        if (contact != null && canReadContacts()) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, contact))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "No contacts app is available.", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
