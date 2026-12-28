package de.loresoft.esp32webradio

import android.view.LayoutInflater
import android.view.ViewGroup
import de.loresoft.esp32webradio.databinding.ItemDiscoveredRadioBinding

/** List cards shared by the selection dialog and the settings page. */
object RadioCards {
    fun addRadio(list: ViewGroup, radio: DiscoveredRadio, onClick: () -> Unit) {
        add(list, radio.listTitle(), radio.listSubtitle(), onClick)
    }

    fun addHotspot(list: ViewGroup, ssid: String, onClick: () -> Unit) {
        val context = list.context
        add(
            list,
            context.getString(R.string.hotspot_title),
            context.getString(R.string.hotspot_subtitle, ssid),
            onClick
        )
    }

    private fun add(list: ViewGroup, title: String, subtitle: String, onClick: () -> Unit) {
        val item = ItemDiscoveredRadioBinding.inflate(LayoutInflater.from(list.context), list, false)
        item.radioTitle.text = title
        item.radioSubtitle.text = subtitle
        item.root.setOnClickListener { onClick() }
        list.addView(item.root)
    }
}
