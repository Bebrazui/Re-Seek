package com.example.deepseekclient.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuUiTreeCompressorTest {
    @Test
    fun compressesVerboseUiHierarchyIntoCompactIndexedLines() {
        val xml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <hierarchy rotation="0">
              <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" bounds="[0,0][1080,2400]">
                <node index="0" text="Wi-Fi" resource-id="android:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="true" bounds="[100,400][500,480]" />
                <node index="1" text="Wi-Fi" resource-id="android:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="true" bounds="[104,402][502,482]" />
                <node index="2" text="Поиск настроек" resource-id="com.android.settings:id/search_bar" class="android.widget.EditText" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="true" bounds="[40,180][1040,260]" />
                <node index="3" text="" resource-id="android:id/switch_widget" class="android.widget.Switch" package="com.android.settings" content-desc="Bluetooth" checkable="true" checked="true" clickable="true" enabled="true" bounds="[880,540][1020,620]" />
                <node index="4" text="Disabled item" resource-id="" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="false" bounds="[100,700][400,760]" />
              </node>
            </hierarchy>
        """.trimIndent()

        val result = ShizukuUiTreeCompressor.compress(xml)
        assertEquals("com.android.settings", result.packageName)
        assertEquals(3, result.elements.size)

        assertEquals("Wi-Fi", result.elements[0].label)
        assertEquals(300, result.elements[0].cx)
        assertEquals(440, result.elements[0].cy)

        assertEquals("edit", result.elements[1].kind)
        assertEquals("on", result.elements[2].kind)
        assertEquals("Bluetooth", result.elements[2].label)

        assertTrue(result.compactText.contains("APP: com.android.settings"))
        assertTrue(result.compactText.contains("[0] \"Wi-Fi\" (tap) @300,440"))
        assertTrue(result.compactText.contains("[1] [edit] \"Поиск настроек\" @540,220"))
        assertTrue(result.compactText.contains("[2] [on] \"Bluetooth\" @950,580"))

        val filtered = ShizukuUiTreeCompressor.compress(xml, filter = "blue")
        assertEquals(1, filtered.elements.size)
        assertEquals("Bluetooth", filtered.elements[0].label)
    }
}
