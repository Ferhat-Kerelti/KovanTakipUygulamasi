package com.ferhat.kovantakip.ui

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.os.LocaleList
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.textfield.TextInputLayout

/**
 * Android 15+ (SDK 35/36) zorunlu edge-to-edge düzeninde üst durum çubuğu
 * ve alt gezinme çubuğu çakışmasını önlemek için sistem boşluklarını uygular;
 * ayrıca sayfadaki tüm metin alanlarına Türkçe klavye (tr) ipucu atar.
 */
fun View.applySystemBarInsets() {
    applyTurkishImeHint()

    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        view.updatePadding(
            left = initialLeft + bars.left,
            top = initialTop + bars.top,
            right = initialRight + bars.right,
            bottom = initialBottom + bars.bottom
        )
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/**
 * Metin alanlarına Türkçe (tr-TR) klavye / karakter seti önceliği verir.
 */
fun View.applyTurkishImeHint() {
    if (this is EditText) {
        imeHintLocales = LocaleList.forLanguageTags("tr-TR")
    } else if (this is ViewGroup) {
        for (i in 0 until childCount) {
            getChildAt(i).applyTurkishImeHint()
        }
    }
}

/**
 * Bir metin alanı (arama çubuğu, giriş formu vb.) odaktayken ekranın boş bir yerine
 * dokunulduğunda imleci temizler ve klavyeyi kapatır.
 */
fun Activity.clearFocusOnOutsideTouch(ev: MotionEvent) {
    if (ev.action != MotionEvent.ACTION_DOWN) return
    val focused = currentFocus as? EditText ?: return

    // TextInputLayout içindeyse (temizle/şifre gözü ikonları dahil) kapsayıcı sınırını baz al
    var container: View = focused
    var p = focused.parent
    while (p is View) {
        if (p is TextInputLayout) {
            container = p
            break
        }
        p = p.parent
    }

    val rect = Rect()
    container.getGlobalVisibleRect(rect)
    if (!rect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
        focused.clearFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(focused.windowToken, 0)
    }
}
