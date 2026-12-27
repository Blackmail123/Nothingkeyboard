package com.example.nothingkeyboard;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.ScaleAnimation;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends Activity {

    public static class NonJumpingScrollView extends ScrollView {
        public NonJumpingScrollView(Context context) { super(context); }
        public NonJumpingScrollView(Context context, AttributeSet attrs) { super(context, attrs); }
        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) { return 0; }
        @Override
        public void requestChildFocus(View child, View focused) {}
    }

    private interface OnToggleChangedListener {
        void onToggle(boolean isOn);
    }

    private static final int REQ_PICK_IMAGE = 1001;

    private Typeface dotMatrixFont;
    private boolean isSystemDark = true;
    private int themeBg, themeSurface, themeText, themeSubtext, themeBorder, themeAccent;
    private String currentAppLanguage = "en";

    private org.json.JSONObject uiStringsMap = null;
    private org.json.JSONObject uiFallbackMap = null;
    private java.util.List<android.widget.TextView> localizedViews = new java.util.ArrayList<>();
    private java.util.List<String> localizedKeys = new java.util.ArrayList<>();

    private void bindLocalizedText(android.widget.TextView tv, String key) {
        localizedViews.add(tv);
        localizedKeys.add(key);
        tv.setTag(0x7f0b0001, key);
        tv.setText(tr(key));
    }

    private void translateViewTree(android.view.View v) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView tv = (android.widget.TextView) v;
            Object tag = tv.getTag(0x7f0b0001);
            String orig = (tag instanceof String) ? (String) tag : tv.getText().toString();
            if (tag == null && orig != null && !orig.isEmpty()) {
                tv.setTag(0x7f0b0001, orig);
            }
            if (orig != null && !orig.isEmpty()) {
                String translated = tr(orig);
                if (!translated.equals(tv.getText().toString())) tv.setText(translated);
            }
            if (tv instanceof android.widget.EditText) {
                android.widget.EditText et = (android.widget.EditText) tv;
                Object htag = et.getTag(0x7f0b0002);
                CharSequence hc = et.getHint();
                String horig = (htag instanceof String) ? (String) htag : (hc != null ? hc.toString() : "");
                if (htag == null && !horig.isEmpty()) et.setTag(0x7f0b0002, horig);
                if (!horig.isEmpty()) et.setHint(tr(horig));
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                translateViewTree(vg.getChildAt(i));
            }
        }
    }

    private void refreshLanguageUi() {
        android.content.SharedPreferences _p = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        if (currentAppLanguage != null && !currentAppLanguage.isEmpty()) {
            _p.edit().putString("current_language", currentAppLanguage).commit();
        }
        loadUiStrings();
        translateViewTree(getWindow().getDecorView().getRootView());
        applyFontToViewTree(getWindow().getDecorView().getRootView());
        for (int i = 0; i < localizedViews.size(); i++) {
            android.widget.TextView _tv = localizedViews.get(i);
            String _k = localizedKeys.get(i);
            if (_tv != null && _k != null) _tv.setText(tr(_k));
        }
    }

    private void loadUiStrings() {
        try {
            java.io.InputStream is = getAssets().open("ui_strings.json");
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            org.json.JSONObject all = new org.json.JSONObject(sb.toString());
            uiFallbackMap = all.optJSONObject("en");
            String _lk = (currentAppLanguage != null) ? currentAppLanguage.trim().toLowerCase(java.util.Locale.US) : "en";
            uiStringsMap = all.optJSONObject(_lk);
            if (uiStringsMap == null && _lk.contains("_")) uiStringsMap = all.optJSONObject(_lk.split("_")[0]);
            if (uiStringsMap == null && _lk.contains("-")) uiStringsMap = all.optJSONObject(_lk.split("-")[0]);
            if (uiStringsMap == null) uiStringsMap = uiFallbackMap;
        } catch (Exception e) {
            android.util.Log.e("NothingKeyboard", "ui_strings error", e);
        }
    }

    private String trKey(String key, String fallback) {
        if (uiStringsMap != null && uiStringsMap.has(key)) return uiStringsMap.optString(key, fallback);
        if (uiFallbackMap != null && uiFallbackMap.has(key)) return uiFallbackMap.optString(key, fallback);
        return fallback;
    }

    private String tr(String en) {
        if (en == null) return "";
        switch (en) {
            case "SELECT KEYBOARD LANGUAGE": return trKey("select_lang", en);
            case "01. LIVE SCRATCHPAD & TEST AREA": return trKey("sec_01", en);
            case "02. SYSTEM ACTIVATION & SETUP": return trKey("sec_02", en);
            case "03. THEMES & COLORWAYS": return trKey("sec_03", en);
            case "04. ACTION KEY CUSTOMIZATION": return trKey("sec_04", en);
            case "05. KEYBOARD GEOMETRY & SIZING": return trKey("sec_05", en);
            case "06. TYPOGRAPHY & KEY SHAPES": return trKey("sec_06", en);
            case "07. KEYBOARD DYNAMICS": return trKey("sec_07", en);
            case "Keyboard Bar Icons": return trKey("tog_bar_icons", en);
            case "Show Comma Key (,)": return trKey("tog_comma_key", en);
            case "1. App Launcher Icon": return trKey("menu_icon", en);
            case "2. APK Font Style": return trKey("menu_font", en);
            case "3. APK Font Size": return trKey("menu_font_size", en);
            case "4. About & Features": return trKey("menu_about", en);
            case "SELECT APK FONT SIZE": return trKey("select_font_size", en);
            case "3. About & Features": return trKey("menu_about", en);
            case "1. ACTIVATE IN INPUT SETTINGS": return trKey("btn_activate", en);
            case "2. SELECT / SWITCH DEFAULT KEYBOARD": return trKey("btn_select_kb", en);
            case "RESET ACTION KEYS TO DEFAULT": return trKey("btn_reset_action", en);
            case "MANAGE 3 KEYBOARD SLOTS (100+)": return trKey("btn_manage_langs", en);
            case "RESET ALL DEFAULTS": return trKey("btn_reset_all", en);
            case "Tap inside to test typing, auto-caps & themes.": return trKey("sub_scratch", en);
            case "Enable Nothing Keyboard in Android settings and switch to it as your default keyboard.": return trKey("sub_setup", en);
            case "Adaptive Mode & Custom Photo Background": return trKey("sub_adaptive", en);
            case "Preset Colorways (Tap to Preview & Apply)": return trKey("sub_presets", en);
            case "Enter Button Color": return trKey("sub_enter_col", en);
            case "Shift Key Color": return trKey("sub_shift_col", en);
            case "Delete Button Background Color": return trKey("sub_del_bg", en);
            case "Delete Symbol Color": return trKey("sub_del_sym", en);
            case "Key Height Profile": return trKey("sub_height", en);
            case "Key Density (Full Transparent to Dark Solid)": return trKey("sub_density", en);
            case "Horizontal Key Gap (Column Spacing)": return trKey("sub_gap_h", en);
            case "Vertical Key Gap (Row Spacing)": return trKey("sub_gap_v", en);
            case "Special Characters & Corner Hint Size": return trKey("sub_hint_size", en);
            case "One-Handed Ergonomic Mode": return trKey("sub_one_hand", en);
            case "Key Letters / Font Color Options": return trKey("sub_font_col", en);
            case "Key Shapes (12 Shapes)": return trKey("sub_shapes", en);
            case "Key Label Font Sizing": return trKey("sub_font_size", en);
            case "Font Styles": return trKey("sub_font_styles", en);
            case "Emoji Size Adjustment": return trKey("sub_emoji_size", en);
            case "Key Sound Volume": return trKey("sub_sound_vol", en);
            case "🔍 Search languages, scripts...": return "🔍 " + trKey("search_hint", en);
            case "🔍 Search languages, scripts, country flags...": return "🔍 " + trKey("search_hint", en);
            case "08. AUDIO & HAPTIC FEEDBACK": return trKey("sec_08", en);
            case "09. GLOBAL LANGUAGES": return trKey("sec_09", en);
            case "10. RESET TO DEFAULTS": return trKey("sec_10", en);
            case "Dynamic Recent Emoji": return trKey("tog_dyn_emoji", en);
            case "Haptic Vibration": return trKey("tog_haptic", en);
            case "Key Borders & Outline": return trKey("tog_borders", en);
            case "Keypress Audio Sound": return trKey("tog_sound", en);
            case "Send Text in Selected Font": return trKey("tog_styled_font", en);
            case "Show Emoji Key": return trKey("tog_emoji_key", en);
            case "Top Number Row": return trKey("tog_num_row", en);
            case "Tap here to type and test...": return trKey("hint_test", en);
            case "Type custom emoji to lock (shown when OFF)": return trKey("hint_emoji_lock", en);
            case "ABOUT NOTHING KEYBOARD": return trKey("about_title", en);
            case "SELECT 3 SLOTS (100+)": return trKey("select_3_slots", en);
            case "SELECT APP LAUNCHER ICON": return trKey("select_icon", en);
            case "STUDIO & SYSTEM SETTINGS": return trKey("studio_settings", en);
            case "05. TYPING & ERGONOMICS": return trKey("sec_05", en);
            case "06. FONT STYLES": return trKey("sec_06", en);
            case "01. LANGUAGES": return trKey("sec_01", en);
            case "02. THEMES & COLORS": return trKey("sec_02", en);
            case "03. KEY SHAPES & BORDERS": return trKey("sec_03", en);
            case "04. LAYOUT & DIMENSIONS": return trKey("sec_04", en);
            case "Make Main": return trKey("make_main", en);
            case "MAIN": return trKey("main_badge", en);
            case "ON": return trKey("on", en);
            case "OFF": return trKey("off", en);
            case "Search language...": return trKey("search_hint", en);
            default: return trKey(en, en);
        }
    }

    private FrameLayout rootFrame;
    private View mainContentView;

    private final String[][] EXPANDED_LANGUAGES = {
        {"English (US)", "en", "🇺🇸", "QWERTY"},
        {"English (UK)", "en_gb", "🇬🇧", "QWERTY"},
        {"Marathi (मराठी)", "mr", "🇮🇳", "Devanagari"},
        {"Hindi (हिन्दी)", "hi", "🇮🇳", "Devanagari"},
        {"Sanskrit (संस्कृत)", "sa", "🇮🇳", "Devanagari"},
        {"Nepali (नेपाली)", "ne", "🇳🇵", "Devanagari"},
        {"Gujarati (ગુજરાતી)", "gu", "🇮🇳", "Gujarati"},
        {"Punjabi (ਪੰਜਾਬੀ)", "pa", "🇮🇳", "Gurmukhi"},
        {"Bengali (বাংলা)", "bn", "🇮🇳", "Bengali"},
        {"Assamese (অসমীয়া)", "as", "🇮🇳", "Bengali"},
        {"Odia (ଓଡ଼ିଆ)", "or", "🇮🇳", "Odia"},
        {"Tamil (தமிழ்)", "ta", "🇮🇳", "Tamil"},
        {"Telugu (తెలుగు)", "te", "🇮🇳", "Telugu"},
        {"Kannada (ಕನ್ನಡ)", "kn", "🇮🇳", "Kannada"},
        {"Malayalam (മലയാളം)", "ml", "🇮🇳", "Malayalam"},
        {"Urdu (اردو)", "ur", "🇵🇰", "Arabic"},
        {"Spanish (Español)", "es", "🇪🇸", "QWERTY"},
        {"French (Français)", "fr", "🇫🇷", "AZERTY"},
        {"German (Deutsch)", "de", "🇩🇪", "QWERTZ"},
        {"Portuguese (Português)", "pt", "🇧🇷", "QWERTY"},
        {"Italian (Italiano)", "it", "🇮🇹", "QWERTY"},
        {"Dutch (Nederlands)", "nl", "🇳🇱", "QWERTY"},
        {"Polish (Polski)", "pl", "🇵🇱", "QWERTY"},
        {"Russian (Русский)", "ru", "🇷🇺", "Cyrillic"},
        {"Ukrainian (Українська)", "uk", "🇺🇦", "Cyrillic"},
        {"Belarusian (Беларуская)", "be", "🇧🇾", "Cyrillic"},
        {"Bulgarian (Български)", "bg", "🇧🇬", "Cyrillic"},
        {"Serbian (Српски)", "sr", "🇷🇸", "Cyrillic"},
        {"Arabic (العربية)", "ar", "🇸🇦", "Arabic"},
        {"Persian (فارسی)", "fa", "🇮🇷", "Arabic"},
        {"Hebrew (עברית)", "he", "🇮🇱", "Hebrew"},
        {"Turkish (Türkçe)", "tr", "🇹🇷", "QWERTY"},
        {"Greek (Ελληνικά)", "el", "🇬🇷", "Greek"},
        {"Swedish (Svenska)", "sv", "🇸🇪", "QWERTY"},
        {"Norwegian (Norsk)", "no", "🇳🇴", "QWERTY"},
        {"Danish (Dansk)", "da", "🇩🇰", "QWERTY"},
        {"Finnish (Suomi)", "fi", "🇫🇮", "QWERTY"},
        {"Czech (Čeština)", "cs", "🇨🇿", "QWERTZ"},
        {"Slovak (Slovenčina)", "sk", "🇸🇰", "QWERTZ"},
        {"Hungarian (Magyar)", "hu", "🇭🇺", "QWERTZ"},
        {"Romanian (Română)", "ro", "🇷🇴", "QWERTY"},
        {"Croatian (Hrvatski)", "hr", "🇭🇷", "QWERTZ"},
        {"Indonesian (Bahasa)", "id", "🇮🇩", "QWERTY"},
        {"Malay (Melayu)", "ms", "🇲🇾", "QWERTY"},
        {"Filipino (Tagalog)", "tl", "🇵🇭", "QWERTY"},
        {"Vietnamese (Tiếng Việt)", "vi", "🇻🇳", "QWERTY"},
        {"Swahili (Kiswahili)", "sw", "🇰🇪", "QWERTY"},
        {"Hausa (Hausa)", "ha", "🇳🇬", "QWERTY"},
        {"Yoruba (Yorùbá)", "yo", "🇳🇬", "QWERTY"},
        {"Thai (ไทย)", "th", "🇹🇭", "Thai"},
        {"Korean (한국어)", "ko", "🇰🇷", "Hangul"},
        {"Japanese (日本語)", "ja", "🇯🇵", "Kana"},
        {"Chinese (中文)", "zh", "🇨🇳", "Zhuyin"},
        {"Kazakh (Қазақша)", "kk", "🇰🇿", "Cyrillic"},
        {"Afrikaans (Afrikaans)", "af", "🇿🇦", "QWERTY"}
    };

    private final String[][] THEME_PRESETS = {
        {"Dynamic Pitch", "dark", "#080808", "#161618", "#FFFFFF", "#D71921"},
        {"Industrial Grey", "grey", "#1E1E20", "#2C2C30", "#EEEEEE", "#E0E0E0"},
        {"Chalk White", "light", "#F2F2F5", "#FFFFFF", "#111111", "#D71921"},
        {"Graphite Ash", "ash", "#101012", "#1E1E22", "#E0E0E0", "#9E9E9E"},
        {"Paper Crisp", "paper", "#FAFAFC", "#FFFFFF", "#141416", "#2979FF"},
        {"Cyber Red", "cyber", "#0D0204", "#21070B", "#FFD9DB", "#FF1744"},
        {"Ivory Pearl", "ivory", "#F8F6F0", "#FFFFFF", "#1F1E1C", "#D97706"},
        {"Slate Ghost", "ghost", "#0B1116", "#16212A", "#E0F7FA", "#00E5FF"},
        {"Amber Glow", "amber", "#0E0B05", "#1F190D", "#FFE8B2", "#FFB300"},
        {"Warm Cream", "cream", "#F7F3E8", "#FFFDF7", "#1C1917", "#D71921"},
        {"Matrix Emerald", "matrix", "#030D05", "#08210D", "#B9F6CA", "#00E676"},
        {"Lavender Mist", "lavender", "#F3EFFA", "#FFFFFF", "#1E1B4B", "#7C3AED"},
        {"Deep Violet", "violet", "#090414", "#170B30", "#F3E5F5", "#D500F9"},
        {"Sky Mist", "mist", "#EFF5FA", "#FFFFFF", "#0F172A", "#0284C7"},
        {"Nordic Frost", "frost", "#0D151E", "#192636", "#E1F5FE", "#80D8FF"},
        {"Peach Blush", "peach", "#FDF2EE", "#FFFFFF", "#291815", "#EA580C"},
        {"Sunset Coral", "coral", "#140605", "#290D0B", "#FBE9E7", "#FF6E40"},
        {"Toxic Lime", "lime", "#070C02", "#142105", "#F9FBE7", "#AEEA00"},
        {"Mint Daylight", "daymint", "#EEF8F2", "#FFFFFF", "#0E1E16", "#059669"},
        {"Tokyo Neon", "neon", "#070117", "#190438", "#FFD6F0", "#FF007F"},
        {"Silver Cloud", "silver", "#E9ECEF", "#F8F9FA", "#18181B", "#2563EB"},
        {"Mono Stealth", "stealth", "#000000", "#111111", "#999999", "#555555"},
        {"Carbon Navy", "navy", "#070D17", "#101E33", "#E3F2FD", "#448AFF"},
        {"Desert Sand", "sand", "#14100C", "#261F18", "#FFF3E0", "#FFCC80"}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences _langPrefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        currentAppLanguage = _langPrefs.getString("current_language", "en");
        loadUiStrings();
        cleanupOldPresetWallpapers();

        SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        String savedApkFont = prefs.getString("apk_font_style", "dot");
        applyApkFontStyle(savedApkFont);

        if (prefs.getString("selected_theme", "default").startsWith("pic_")) {
            prefs.edit().putString("selected_theme", "default").apply();
        }

        resolveDynamicTheme();

        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(themeBg);

        mainContentView = buildMainSettingsView();
        mainContentView.setVisibility(View.GONE);
        rootFrame.addView(mainContentView);

        final RelativeLayout splashView = new RelativeLayout(this);
        splashView.setBackgroundColor(themeBg);
        splashView.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView centerTitle = new TextView(this);
        centerTitle.setText("Nothing keyboard");
        centerTitle.setTextSize(26);
        centerTitle.setTextColor(themeText);
        if (dotMatrixFont != null) centerTitle.setTypeface(dotMatrixFont);
        centerTitle.setGravity(Gravity.CENTER);

        RelativeLayout.LayoutParams centerParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
        centerParams.addRule(RelativeLayout.CENTER_IN_PARENT);
        splashView.addView(centerTitle, centerParams);

        final TextView bottomCredit = new TextView(this);
        bottomCredit.setText("Build By Blackmail");
        bottomCredit.setTextSize(12);
        bottomCredit.setTextColor(themeAccent);
        if (dotMatrixFont != null) bottomCredit.setTypeface(dotMatrixFont);
        bottomCredit.setGravity(Gravity.CENTER);
        bottomCredit.setPadding(0, 0, 0, 90);

        AlphaAnimation flashAnim = new AlphaAnimation(1.0f, 0.2f);
        flashAnim.setDuration(400);
        flashAnim.setRepeatMode(Animation.REVERSE);
        flashAnim.setRepeatCount(4);
        bottomCredit.startAnimation(flashAnim);

        RelativeLayout.LayoutParams bottomParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
        bottomParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        splashView.addView(bottomCredit, bottomParams);

        rootFrame.addView(splashView);
        setContentView(rootFrame);

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                bottomCredit.clearAnimation();
                AnimationSet zoomFlySet = new AnimationSet(true);
                ScaleAnimation scaleAnim = new ScaleAnimation(1.0f, 3.0f, 1.0f, 3.0f, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
                scaleAnim.setDuration(1200);
                AlphaAnimation fadeAnim = new AlphaAnimation(1.0f, 0.0f);
                fadeAnim.setDuration(1200);
                zoomFlySet.addAnimation(scaleAnim);
                zoomFlySet.addAnimation(fadeAnim);
                zoomFlySet.setFillAfter(true);
                splashView.startAnimation(zoomFlySet);

                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        splashView.setVisibility(View.GONE);
                        checkFirstTimeLanguageSetup();
                    }
                }, 1200);
            }
        }, 1400);
    }

    private void checkFirstTimeLanguageSetup() {
        SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        boolean isFirstTime = !prefs.getBoolean("first_launch_lang_done", false);
        if (isFirstTime) {
            showInitialLanguageSelectionDialog();
        } else {
            mainContentView.setVisibility(View.VISIBLE);
        }
    }

    private void showInitialLanguageSelectionDialog() {
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(themeBg);
        root.setPadding(32, 60, 32, 32);

        int dialogTextColor = isSystemDark ? Color.WHITE : Color.parseColor("#111111");

        TextView tvTitle = new TextView(this);
        tvTitle.setText(tr("SELECT KEYBOARD LANGUAGE"));
        tvTitle.setTextColor(themeAccent);
        tvTitle.setTextSize(18);
        if (dotMatrixFont != null) tvTitle.setTypeface(dotMatrixFont);
        root.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(tr("Choose your primary typing language to begin."));
        tvSub.setTextColor(themeSubtext);
        tvSub.setTextSize(12);
        tvSub.setTypeface(Typeface.MONOSPACE);
        tvSub.setPadding(0, 6, 0, 16);
        root.addView(tvSub);

        final EditText etInitialSearch = new EditText(this);
        etInitialSearch.setHint("🔍 Search languages, scripts...");
        etInitialSearch.setHintTextColor(Color.GRAY);
        etInitialSearch.setTextColor(dialogTextColor);
        etInitialSearch.setTextSize(13);
        etInitialSearch.setPadding(20, 20, 20, 20);

        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#EAEAEF"));
        searchBg.setCornerRadius(14);
        searchBg.setStroke(1, themeBorder);
        etInitialSearch.setBackground(searchBg);
        root.addView(etInitialSearch);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, 16, 0, 0);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        renderInitialLangItems(list, prefs, dialog, "", dialogTextColor);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));

        etInitialSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderInitialLangItems(list, prefs, dialog, s.toString().trim().toLowerCase(), isSystemDark ? Color.WHITE : Color.parseColor("#111111"));
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        dialog.setContentView(root);
        dialog.setCancelable(false);
        dialog.show();
    }

    private void renderInitialLangItems(LinearLayout list, final SharedPreferences prefs, final Dialog dialog, String filter, int itemTextColor) {
        list.removeAllViews();
        for (final String[] l : EXPANDED_LANGUAGES) {
            final String name = l[0];
            final String code = l[1];
            final String flag = l[2];
            final String script = l[3];

            String q = (filter == null) ? "" : filter.trim().toLowerCase();
            if (!q.isEmpty() && !name.toLowerCase().contains(q) && !script.toLowerCase().contains(q) && !code.toLowerCase().contains(q) && !flag.contains(q)) {
                continue;
            }

            Button btn = new Button(this);
            btn.setText(flag + "  " + name + " (" + script + ")");
            btn.setTextSize(13);
            btn.setTypeface(Typeface.MONOSPACE);
            btn.setTextColor(itemTextColor);
            btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            btn.setPadding(28, 20, 28, 20);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(isSystemDark ? Color.parseColor("#151517") : Color.parseColor("#E5E5E9"));
            bg.setCornerRadius(14);
            bg.setStroke(1, themeBorder);
            btn.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 120);
            lp.setMargins(0, 0, 0, 12);
            btn.setLayoutParams(lp);

            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit()
                        .putString("current_language", code)
                        .putString("active_languages", code.equals("en") ? "en,mr,hi" : (code + ",en"))
                                    .putBoolean("first_launch_lang_done", true)
                                    .apply();
                            currentAppLanguage = code;
                            dialog.dismiss();

        currentAppLanguage = code;
        refreshLanguageUi();
                    dialog.dismiss();
                    refreshMainUiLanguage();
                    mainContentView.setVisibility(View.VISIBLE);
                    Toast.makeText(MainActivity.this, name + " Selected", Toast.LENGTH_SHORT).show();
                }
            });
            list.addView(btn);
        }
    }

    private float apkFontScale = 1.0f;

    private Typeface loadDotoTypeface(int weight, int roundness) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                Typeface tf = new Typeface.Builder(getAssets(), "fonts/doto.ttf")
                        .setFontVariationSettings("'wght' " + weight + ", 'ROND' " + roundness)
                        .build();
                if (tf != null) return tf;
            }
            return Typeface.createFromAsset(getAssets(), "fonts/doto.ttf");
        } catch (Exception e) {
            return Typeface.MONOSPACE;
        }
    }

    private Typeface loadDotoTypeface(int weight) {
        int r = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE).getInt("doto_round", 100);
        return loadDotoTypeface(weight, r);
    }

    private void applyApkFontStyle(String style) {
        apkFontScale = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE).getFloat("apk_font_scale", 1.0f);
        switch (style) {
            case "simple": dotMatrixFont = Typeface.DEFAULT; break;
            case "mono": dotMatrixFont = Typeface.MONOSPACE; break;
            case "sans": dotMatrixFont = Typeface.SANS_SERIF; break;
            case "serif": dotMatrixFont = Typeface.SERIF; break;
            case "bold_sans": dotMatrixFont = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); break;
            case "casual": dotMatrixFont = Typeface.create("casual", Typeface.NORMAL); break;
            case "bold_italic": dotMatrixFont = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC); break;
            case "dot":
            default:
                try { dotMatrixFont = loadDotoTypeface(getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE).getInt("doto_weight", 600)); }
                catch (Exception e) { dotMatrixFont = Typeface.MONOSPACE; }
                break;
        }
    }

    private void applyFontToViewTree(android.view.View v) {
        if (v == null || dotMatrixFont == null) return;
        if (v instanceof android.widget.TextView) {
            android.widget.TextView _stv = (android.widget.TextView) v;
            Object _szTag = _stv.getTag(0x7f0b0004);
            float _baseSp;
            if (_szTag instanceof Float) {
                _baseSp = (Float) _szTag;
            } else {
                float _sd = getResources().getDisplayMetrics().scaledDensity;
                _baseSp = (_sd > 0f) ? (_stv.getTextSize() / _sd) : 12f;
                _stv.setTag(0x7f0b0004, _baseSp);
            }
            if (apkFontScale >= 0.7f && apkFontScale <= 1.5f) {
                _stv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, _baseSp * apkFontScale);
            }
            android.widget.TextView tv = (android.widget.TextView) v;
            if (!Boolean.TRUE.equals(tv.getTag(0x7f0b0003))) {
                Typeface cur = tv.getTypeface();
                int st = (cur != null) ? cur.getStyle() : Typeface.NORMAL;
                if (st != Typeface.NORMAL) tv.setTypeface(dotMatrixFont, st);
                else tv.setTypeface(dotMatrixFont);
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) applyFontToViewTree(vg.getChildAt(i));
        }
    }

    private void cleanupOldPresetWallpapers() {
        File dir = getFilesDir();
        if (dir != null && dir.listFiles() != null) {
            for (File f : dir.listFiles()) {
                if (f.getName().startsWith("pic_") && f.getName().endsWith(".jpg")) {
                    f.delete();
                }
            }
        }
    }

    private void resolveDynamicTheme() {
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isSystemDark = (nightMode != Configuration.UI_MODE_NIGHT_NO);

        if (isSystemDark) {
            themeBg = Color.parseColor("#080808");
            themeSurface = Color.parseColor("#141414");
            themeText = Color.parseColor("#FFFFFF");
            themeSubtext = Color.parseColor("#808080");
            themeBorder = Color.parseColor("#262626");
        } else {
            themeBg = Color.parseColor("#F5F5F7");
            themeSurface = Color.parseColor("#FFFFFF");
            themeText = Color.parseColor("#111111");
            themeSubtext = Color.parseColor("#6B6B76");
            themeBorder = Color.parseColor("#E0E0E5");
        }
        themeAccent = Color.parseColor("#D71921");
    }

    private void applyColorSwatchStyle(Button b, String hex, boolean isSelected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12);
        int textColor = Color.WHITE;

        if ("default".equalsIgnoreCase(hex)) {
            int defColor = isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#E0E0E0");
            bg.setColor(defColor);
            textColor = themeText;
        } else if ("transparent".equalsIgnoreCase(hex)) {
            bg.setColor(Color.TRANSPARENT);
            textColor = themeText;
        } else {
            try {
                int parsedColor = Color.parseColor(hex);
                bg.setColor(parsedColor);
                double luminance = (0.299 * Color.red(parsedColor)) + (0.587 * Color.green(parsedColor)) + (0.114 * Color.blue(parsedColor));
                textColor = (luminance > 150.0) ? Color.BLACK : Color.WHITE;
            } catch (Exception e) {
                bg.setColor(themeSurface);
                textColor = themeText;
            }
        }

        if (isSelected) {
            int highlightStroke = isSystemDark ? Color.WHITE : Color.BLACK;
            if ("#FFFFFF".equalsIgnoreCase(hex)) highlightStroke = themeAccent;
            bg.setStroke(4, highlightStroke);
        } else {
            bg.setStroke(1, "transparent".equalsIgnoreCase(hex) ? Color.GRAY : Color.parseColor("#66888888"));
        }

        b.setTextColor(textColor);
        b.setBackground(bg);
    }

    private Button createColorSwatchChip(String name, String hex, boolean isSelected) {
        Button b = new Button(this);
        b.setText(name);
        b.setTag(hex);
        b.setTextSize(10);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        applyColorSwatchStyle(b, hex, isSelected);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(260, 95);
        p.setMargins(6, 4, 6, 4);
        b.setLayoutParams(p);
        return b;
    }

    private void updateColorSwatchRow(ViewGroup row, Button activeBtn) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child instanceof Button) {
                Button b = (Button) child;
                String hex = (b.getTag() != null) ? b.getTag().toString() : "default";
                applyColorSwatchStyle(b, hex, b == activeBtn);
            }
        }
    }

    private Button createStandardChip(String name, boolean isSelected) {
        Button b = new Button(this);
        b.setText(name);
        b.setTextSize(11);
        b.setTypeface(dotMatrixFont != null ? dotMatrixFont : Typeface.MONOSPACE);
        b.setTextColor(isSelected ? Color.WHITE : themeText);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSelected ? themeAccent : (isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#E0E0E0")));
        bg.setCornerRadius(12);
        bg.setStroke(1, isSelected ? themeAccent : Color.GRAY);
        b.setBackground(bg);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 103);
        b.setMinWidth(281); b.setMinimumWidth(281); b.setPadding(20, 0, 20, 0); b.setSingleLine(true); // scaled-ui
        p.setMargins(6, 4, 6, 4);
        b.setLayoutParams(p);
        return b;
    }

    private void updateChipRowSelection(ViewGroup row, Button activeBtn) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child instanceof Button) {
                Button b = (Button) child;
                boolean selected = (b == activeBtn);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(selected ? themeAccent : (isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#E0E0E0")));
                b.setTextColor(selected ? Color.WHITE : themeText);
                bg.setCornerRadius(12);
                bg.setStroke(1, selected ? themeAccent : Color.GRAY);
                b.setBackground(bg);
            }
        }
    }

    private LinearLayout createToggleRow(final String labelText, final String prefKey, final boolean defaultVal, final OnToggleChangedListener extraListener) {
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        boolean currentState = prefs.getBoolean(prefKey, defaultVal);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(4, 12, 4, 12);
        row.setLayoutParams(rowLp);

        TextView tvLabel = new TextView(this);
        bindLocalizedText(tvLabel, labelText);
        tvLabel.setTextSize(13);
        tvLabel.setTypeface(dotMatrixFont != null ? dotMatrixFont : Typeface.MONOSPACE);
        tvLabel.setTextColor(themeText);
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        row.addView(tvLabel);

        final Button btnToggle = new Button(this);
        btnToggle.setText(tr(currentState ? "ON" : "OFF"));
        btnToggle.setTag(0x7f0b0001, currentState ? "ON" : "OFF");
        btnToggle.setTextSize(12);
        btnToggle.setTypeface(dotMatrixFont != null ? dotMatrixFont : Typeface.MONOSPACE, Typeface.BOLD);
        btnToggle.setFocusable(false);
        btnToggle.setFocusableInTouchMode(false);
        applyTogglePillStyle(btnToggle, currentState);

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 89);
        btnToggle.setMinWidth(157); btnToggle.setMinimumWidth(157); btnToggle.setPadding(18, 0, 18, 0); btnToggle.setSingleLine(true); // scaled-ui
        btnLp.setMargins(12, 0, 0, 0);
        btnToggle.setLayoutParams(btnLp);

        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean newState = !prefs.getBoolean(prefKey, defaultVal);
                            prefs.edit().putBoolean(prefKey, newState).apply();
                btnToggle.setText(tr(newState ? "ON" : "OFF"));
                btnToggle.setTag(0x7f0b0001, newState ? "ON" : "OFF");
                applyTogglePillStyle(btnToggle, newState);
                Toast.makeText(MainActivity.this, labelText + ": " + (newState ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                if (extraListener != null) extraListener.onToggle(newState);
            }
        });

        row.addView(btnToggle);
        return row;
    }

    private void applyTogglePillStyle(Button btn, boolean isOn) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(14);
        if (isOn) {
            bg.setColor(themeAccent);
            bg.setStroke(1, themeAccent);
            btn.setTextColor(Color.WHITE);
        } else {
            bg.setColor(isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#E0E0E5"));
            bg.setStroke(1, Color.GRAY);
            btn.setTextColor(themeText);
        }
        btn.setBackground(bg);
    }

    private View createThemeSwatchCard(String name, String bgHex, String keyHex, String textHex, String accentHex, boolean isSelected) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(18, 16, 18, 16);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(18);
        bg.setStroke(isSelected ? 3 : 1, isSelected ? themeAccent : Color.parseColor("#44888888"));
        card.setBackground(bg);

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextSize(11);
        tvName.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvName.setTextColor(Color.parseColor(textHex));
        tvName.setSingleLine(true);
        card.addView(tvName);

        LinearLayout miniKeysRow = new LinearLayout(this);
        miniKeysRow.setOrientation(LinearLayout.HORIZONTAL);
        miniKeysRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mkLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mkLp.setMargins(0, 14, 0, 0);
        miniKeysRow.setLayoutParams(mkLp);

        String[] sampleLetters = {"Q", "W", "E"};
        for (String ch : sampleLetters) {
            TextView k = new TextView(this);
            k.setText(ch);
            k.setTextSize(9);
            k.setTypeface(Typeface.MONOSPACE);
            k.setTextColor(Color.parseColor(textHex));
            k.setGravity(Gravity.CENTER);
            GradientDrawable kBg = new GradientDrawable();
            kBg.setColor(Color.parseColor(keyHex));
            kBg.setCornerRadius(8);
            kBg.setStroke(1, Color.parseColor("#33888888"));
            k.setBackground(kBg);
            LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(0, 42, 1.0f);
            kLp.setMargins(0, 0, 6, 0);
            k.setLayoutParams(kLp);
            miniKeysRow.addView(k);
        }

        TextView enterSwatch = new TextView(this);
        enterSwatch.setText("↵");
        enterSwatch.setTextSize(10);
        enterSwatch.setTextColor(Color.WHITE);
        enterSwatch.setGravity(Gravity.CENTER);
        GradientDrawable eBg = new GradientDrawable();
        eBg.setColor(Color.parseColor(accentHex));
        eBg.setCornerRadius(8);
        enterSwatch.setBackground(eBg);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, 42, 1.3f);
        enterSwatch.setLayoutParams(eLp);
        miniKeysRow.addView(enterSwatch);

        card.addView(miniKeysRow);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        cardLp.setMargins(6, 6, 6, 6);
        card.setLayoutParams(cardLp);
        return card;
    }

    private Button createCleanMenuButton(String title, boolean isAccent) {
        Button btn = new Button(this);
        btn.setText(tr(title));
        btn.setTag(0x7f0b0001, title);
        btn.setTextSize(13);
        btn.setTypeface(dotMatrixFont != null ? dotMatrixFont : Typeface.MONOSPACE, Typeface.BOLD);
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setPadding(24, 16, 24, 16);
        btn.setAllCaps(false);
        btn.setFocusable(false);
        btn.setFocusableInTouchMode(false);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(14);
        if (isAccent) {
            bg.setColor(themeAccent);
            bg.setStroke(1, themeAccent);
            btn.setTextColor(Color.WHITE);
        } else {
            bg.setColor(isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#EAEAEF"));
            bg.setStroke(1, themeBorder);
            btn.setTextColor(themeText);
        }
        btn.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 105);
        lp.setMargins(0, 10, 0, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void openTopRightMenu() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(28, 28, 28, 28);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.WHITE);
        bg.setCornerRadius(22);
        bg.setStroke(1, themeBorder);
        layout.setBackground(bg);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvM = new TextView(this);
        tvM.setText("NOTHING // MENU");
        tvM.setTextSize(15);
        tvM.setTextColor(themeAccent);
        if (dotMatrixFont != null) tvM.setTypeface(dotMatrixFont);
        tvM.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        topRow.addView(tvM);

        Button btnClose = new Button(this);
        btnClose.setText("✕");
        btnClose.setTextSize(14);
        btnClose.setTextColor(themeText);
        btnClose.setBackgroundColor(Color.TRANSPARENT);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        topRow.addView(btnClose);
        layout.addView(topRow);

        Button btnIcon = createCleanMenuButton("1. App Launcher Icon", false);
        btnIcon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openIconSwitcherDialog(); }
        });
        layout.addView(btnIcon);

        Button btnApkFont = createCleanMenuButton("2. APK Font Style", false);
        btnApkFont.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openApkFontDialog(); }
        });
        layout.addView(btnApkFont);

        Button btnApkFontSize = createCleanMenuButton("3. APK Font Size", false);
        btnApkFontSize.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openApkFontSizeDialog(); }
        });
        layout.addView(btnApkFontSize);

        Button btnAbout = createCleanMenuButton("4. About & Features", true);
        btnAbout.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openAboutSecurityDialog(); }
        });
        layout.addView(btnAbout);

        applyFontToViewTree(layout);
        d.setContentView(layout);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.90), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        d.show();
    }

    private void openApkFontDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        String curStyle = prefs.getString("apk_font_style", "dot");

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(28, 28, 28, 28);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.WHITE);
        bg.setCornerRadius(22);
        bg.setStroke(1, themeBorder);
        l.setBackground(bg);

        TextView t = new TextView(this);
        t.setText(tr("SELECT APK FONT STYLE"));
        t.setTextColor(themeAccent);
        t.setTextSize(15);
        if (dotMatrixFont != null) t.setTypeface(dotMatrixFont);
        t.setPadding(0, 0, 0, 10);
        l.addView(t);

        final String[][] apkFonts = {
            {"NDot Matrix", "dot"},
            {"𝚂𝚒𝚖𝚙𝚕𝚎", "simple"},
            {"Monospace", "mono"},
            {"Sans-Serif", "sans"},
            {"Serif Classic", "serif"},
            {"Bold Sans", "bold_sans"}
        };

        for (final String[] af : apkFonts) {
            boolean isActive = af[1].equals(curStyle);
            Button b = createCleanMenuButton(af[0] + (isActive ? "  ✓" : ""), isActive);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putString("apk_font_style", af[1]).putString("font_style", af[1]).apply();
                    applyApkFontStyle(af[1]);
                    d.dismiss();
                    refreshMainUiLanguage();
                    Toast.makeText(MainActivity.this, "APK Font: " + af[0], Toast.LENGTH_SHORT).show();
                }
            });
            l.addView(b);
        }

        d.setContentView(l);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.90), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        d.show();
    }

    private void openIconSwitcherDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        String curAlias = prefs.getString("active_launcher_alias", ".IconNothingKb");

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(28, 28, 28, 28);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.WHITE);
        bg.setCornerRadius(22);
        bg.setStroke(1, themeBorder);
        l.setBackground(bg);

        TextView t = new TextView(this);
        t.setText("SELECT APP LAUNCHER ICON");
        t.setTextColor(themeAccent);
        t.setTextSize(15);
        if (dotMatrixFont != null) t.setTypeface(dotMatrixFont);
        t.setPadding(0, 0, 0, 10);
        l.addView(t);

        final String[][] icons = {
            {"Nothing Keyboard (Default)", ".IconNothingKb"},
            {"Nothing Classic Dot", ".IconRedDot"},
            {"Glyph Matrix White", ".IconGlyphWhite"},
            {"Dark Matrix HUD", ".IconDarkMatrix"},
            {"Stealth Pitch Black", ".IconStealthBlack"},
            {"Cyber Neon Red", ".IconCyberRed"}
        };

        for (final String[] ic : icons) {
            boolean isActive = ic[1].equals(curAlias);
            Button b = createCleanMenuButton(ic[0] + (isActive ? "  ✓" : ""), isActive);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putString("active_launcher_alias", ic[1]).apply();
                    setLauncherIconAlias(ic[1]);
                    d.dismiss();
                    Toast.makeText(MainActivity.this, ic[0] + " Applied", Toast.LENGTH_SHORT).show();
                }
            });
            l.addView(b);
        }

        d.setContentView(l);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.90), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        d.show();
    }

    private void setLauncherIconAlias(String targetAlias) {
        PackageManager pm = getPackageManager();
        String[] allAliases = {".IconNothingKb", ".IconRedDot", ".IconGlyphWhite", ".IconDarkMatrix", ".IconStealthBlack", ".IconCyberRed"};

        for (String a : allAliases) {
            if (!a.equals(targetAlias)) {
                try {
                    pm.setComponentEnabledSetting(
                        new ComponentName(getPackageName(), getPackageName() + a),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    );
                } catch (Exception ignored) {}
            }
        }
        try {
            pm.setComponentEnabledSetting(
                new ComponentName(getPackageName(), getPackageName() + targetAlias),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            );
        } catch (Exception ignored) {}
    }

    private void openApkFontSizeDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        float curScale = prefs.getFloat("apk_font_scale", 1.0f);

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(28, 28, 28, 28);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.WHITE);
        bg.setCornerRadius(22);
        bg.setStroke(1, themeBorder);
        l.setBackground(bg);

        TextView t = new TextView(this);
        t.setText(tr("SELECT APK FONT SIZE"));
        t.setTextColor(themeAccent);
        t.setTextSize(15);
        if (dotMatrixFont != null) t.setTypeface(dotMatrixFont, Typeface.BOLD);
        t.setPadding(0, 0, 0, 10);
        l.addView(t);

        final String[] labels = {"Small (85%)", "Compact (92%)", "Default (100%)", "Large (110%)", "Extra Large (120%)"};
        final float[] scales = {0.85f, 0.92f, 1.00f, 1.10f, 1.20f};

        for (int i = 0; i < scales.length; i++) {
            final String label = labels[i];
            final float scaleVal = scales[i];
            boolean isActive = Math.abs(curScale - scaleVal) < 0.02f;
            Button b = createCleanMenuButton(label + (isActive ? "  ✓" : ""), isActive);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putFloat("apk_font_scale", scaleVal).apply();
                    apkFontScale = scaleVal;
                    d.dismiss();
                    refreshMainUiLanguage();
                    Toast.makeText(MainActivity.this, "APK Font Size: " + label, Toast.LENGTH_SHORT).show();
                }
            });
            l.addView(b);
        }

        applyFontToViewTree(l);
        d.setContentView(l);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.90), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        d.show();
    }

    private void addAboutBlock(LinearLayout parent, String heading, String body) {
        TextView h = new TextView(this);
        h.setText(heading);
        h.setTextColor(themeAccent);
        h.setTextSize(15.5f);
        if (dotMatrixFont != null) h.setTypeface(dotMatrixFont, Typeface.BOLD);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(0, 22, 0, 8);
        h.setLayoutParams(hlp);
        parent.addView(h);

        TextView b = new TextView(this);
        b.setText(body);
        b.setTextColor(themeText);
        b.setTextSize(14f);
        b.setLineSpacing(6f, 1.22f);
        if (dotMatrixFont != null) b.setTypeface(dotMatrixFont);
        parent.addView(b);
    }

    private void openAboutSecurityDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(28, 28, 28, 24);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.WHITE);
        bg.setCornerRadius(22);
        bg.setStroke(1, themeBorder);
        outer.setBackground(bg);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(0, 0, 0, 10);

        TextView t = new TextView(this);
        t.setText(tr("ABOUT NOTHING KEYBOARD"));
        t.setTextColor(themeAccent);
        t.setTextSize(18);
        if (dotMatrixFont != null) t.setTypeface(dotMatrixFont, Typeface.BOLD);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        topRow.addView(t);

        Button btnClose = new Button(this);
        btnClose.setText("✕");
        btnClose.setTextSize(16);
        btnClose.setTextColor(themeText);
        btnClose.setBackgroundColor(Color.TRANSPARENT);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        topRow.addView(btnClose);
        outer.addView(topRow);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(true);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int)(getResources().getDisplayMetrics().heightPixels * 0.68));
        sv.setLayoutParams(svLp);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(4, 4, 8, 16);

        addAboutBlock(content, "1. PRIVACY & SECURITY (UPDATED)",
            "• Zero network permissions: requests only android.permission.VIBRATE (no INTERNET, storage, contacts, or location).\n" +
            "• Blocked backups: android:allowBackup is false, preventing ADB and cloud backups of settings or saved words.\n" +
            "• Locked IME service: enforces android.permission.BIND_INPUT_METHOD so third-party apps cannot bind to the keyboard.\n" +
            "• Password, PIN & Incognito protection: isSensitiveField() stops word learning and clears pending Send tracking in text/visible/web passwords, numeric PINs (TYPE_NUMBER_VARIATION_PASSWORD), and Incognito fields (IME_FLAG_NO_PERSONALIZED_LEARNING).\n" +
            "• Private local storage: learned words and preferences stay inside sandboxed MODE_PRIVATE SharedPreferences.\n" +
            "• Note: Protection depends on apps declaring sensitive/incognito flags (some terminal prompts like sudo omit them). Self-signed local builds do not include Play Store R8 obfuscation or .aab signing.");

        addAboutBlock(content, "2. ALL FEATURES & SETTINGS",
            "• Adaptive Top Bar: shows 4 transparent shortcuts (Settings, One-Handed, Resize, PC Mode) when the text box is empty, and automatically switches to the ••• menu + 3-slot predictions the moment you start typing.\n" +
            "• Offline Smart Predictions: Trie + bigram engine runs off the main thread, shows your exact typed match first, and mirrors lowercase, Title Case, or UPPERCASE automatically.\n" +
            "• Smart Word Learning: learns on Space, Enter, and app Send triggers (2-use anti-typo rule) with up to 5,000 English words and 2,500 words for other languages.\n" +
            "• Live Single-Row Resize & One-Handed Mode: adjust key height (- | px | + | Reset | ✓) or flip between Left, Right, and Full width without leaving your app.\n" +
            "• Deep Visual Studio: preset colorways, custom gallery photo backgrounds with pinch-to-zoom cropping, 12 key shapes, key borders/opacity, spacing controls, and 6 switchable app launcher icons.\n" +
            "• Global Languages & Fonts: 100+ typing layouts (3 quick-switch spacebar slots), 55-language app/keyboard UI, synced APK + keyboard fonts, and adjustable APK Font Size (85% to 120%) in the 3-dot menu.\n" +
            "• Audio & Haptics: keypress sound with 0-100% volume slider plus customizable vibration feedback.");

        addAboutBlock(content, "3. DYNAMIC EMOJI WORKING",
            "• Dynamic Recent Emoji (ON): the emoji key automatically updates to display and insert your most recently used emoji, keeping your latest reactions one tap away.\n" +
            "• Locked Custom Emoji (OFF): turning Dynamic Recent Emoji OFF reveals a custom emoji box in Section 07 so you can pin one favorite emoji permanently to the key.\n" +
            "• Smart Emoji Suggestions: while typing supported keywords, matching emojis automatically appear in the suggestion bar for quick insertion.\n" +
            "• Emoji Key & Sizing: toggle Show Emoji Key ON/OFF anytime in Section 07; when ON, Emoji Size Adjustment lets you scale emoji size cleanly from 18sp to 32sp.");

        addAboutBlock(content, "4. PC MODE, ?123 HOLD CTRL & SHORTCUTS",
            "• Hold ?123 as Instant CTRL (Works Anytime): press and hold ?123 with one finger on the letters layout and tap any letter with your other finger to fire a Ctrl shortcut immediately — even when the PC Mode bar is closed.\n" +
            "• Smart Release on ?123: if you press a letter while holding ?123, releasing ?123 keeps you on the letters keyboard instead of switching to symbols. A normal quick tap on ?123 still opens symbols as usual.\n" +
            "• PC Mode Control Bar: tap the keyboard icon on the top bar (or inside the ••• quick menu) to open the desktop row (ESC, TAB, CTRL, ALT, ← ↑ ↓ →) above the number row. Tapping CTRL or ALT arms a one-handed modifier so you can tap the modifier first and then the letter.\n" +
            "• How Keyboard PC Shortcuts Work: both holding ?123 and toggling CTRL/ALT route through handlePcShortcutIfActive() and sendPcKeyEvent(), dispatching real Android hardware KeyEvents (ACTION_DOWN / ACTION_UP with Ctrl/Alt meta flags) directly to the active app.\n" +
            "• Common Shortcuts & Terminals: pair CTRL (or hold ?123) with A (Select All), C (Copy / stop terminal task), V (Paste), X (Cut), or Z (Undo) in supported editors, plus ESC, TAB, and arrow keys in Termux and Acode. Tap the PC icon again to collapse.");

        addAboutBlock(content, "5. WHY NDOT MATRIX DOESN'T WORK ON SENT TEXT",
            "• Messaging apps (WhatsApp, Instagram, SMS) transmit universal Unicode character codes, not font files (.ttf/.otf). The receiver's phone renders text using its own system font.\n" +
            "• doto.ttf is a custom local TrueType font used strictly inside Nothing Keyboard and its settings app; Unicode has no standard dot-matrix alphabet.\n" +
            "• When Send Text in Selected Font is ON, styles mapped to special Unicode blocks (Circled, Braille, Gothic, Double-Struck, Bold Italic, Fullwidth, Small Caps, Squared) transfer to other phones, while NDot Matrix, Simple, Monospace, Sans-Serif, Serif Classic, Bold Sans, and Casual only change on-screen appearance.");

        addAboutBlock(content, "6. HANDLING KEYBOARD LAG OR KEYSTROKE HANGS",
            "• Built-in optimizations: background photo decoding is cached, input restarts skip redundant reloads and full redraws when possible, and dictionary saves run off the main thread.\n" +
            "• Quick fix 1: switch briefly to another keyboard and back, or open Android Settings -> Apps -> Nothing Keyboard -> Force stop.\n" +
            "• Quick fix 2: tap Clear cache (not Clear storage) inside Storage & cache to clear temporary files without losing learned words.\n" +
            "• Quick fix 3: test System Default theme (heavy wallpapers, high transparency/borders, or audio/haptics can drop frames) and try turning off Send Text in Selected Font.\n" +
            "• Quick fix 4: set battery usage to Unrestricted so Android does not suspend the keyboard mid-sentence.\n" +
            "• Reboot the phone for stubborn system-wide freezes. Use Clear storage only as a last resort.");

        addAboutBlock(content, "7. VERSION & CORE ENGINE",
            "• App Version: Nothing Keyboard v1.5.0 (versionCode 6)\n" +
            "• Android Support: minSdk 24 (Android 7.0+) | targetSdk 34 (Android 14)\n" +
            "• Build Architecture: NothingIME.java + MainActivity.java, compiled directly on-device via Termux.");

        sv.addView(content);
        outer.addView(sv);

        Button btnDone = createActionButton("CLOSE", true);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 105);
        dlp.setMargins(0, 14, 0, 0);
        btnDone.setLayoutParams(dlp);
        outer.addView(btnDone);

        applyFontToViewTree(outer);
        d.setContentView(outer);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.92), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        d.show();
    }

    private void refreshMainUiLanguage() {
        SharedPreferences _lp = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        currentAppLanguage = _lp.getString("current_language", currentAppLanguage != null ? currentAppLanguage : "en");
        loadUiStrings();
        if (rootFrame != null && mainContentView != null) {
            localizedViews.clear();
            localizedKeys.clear();
            rootFrame.removeView(mainContentView);
            mainContentView = buildMainSettingsView();
            translateViewTree(mainContentView);
            applyFontToViewTree(mainContentView);
            rootFrame.addView(mainContentView);
        }
    }

    private View buildMainSettingsView() {
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);

        NonJumpingScrollView scroll = new NonJumpingScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(themeBg);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 40, 36, 60);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView title = new TextView(this);
        title.setText("NOTHING // KEYBOARD");
        title.setTextColor(themeText);
        title.setTextSize(24);
        if (dotMatrixFont != null) title.setTypeface(dotMatrixFont);
        titleCol.addView(title);

        TextView subtitle = new TextView(this);
        bindLocalizedText(subtitle, "STUDIO & SYSTEM SETTINGS");
        subtitle.setTextColor(themeSubtext);
        subtitle.setTextSize(12);
        if (dotMatrixFont != null) subtitle.setTypeface(dotMatrixFont); else subtitle.setTypeface(Typeface.MONOSPACE);
        titleCol.addView(subtitle);
        header.addView(titleCol);

        final Button btnDots = new Button(this);
        btnDots.setText("⋮");
        btnDots.setTextSize(26);
        btnDots.setTextColor(themeAccent);
        btnDots.setBackgroundColor(Color.TRANSPARENT);
        btnDots.setPadding(20, 10, 20, 10);
        btnDots.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openTopRightMenu(); }
        });
        header.addView(btnDots);
        layout.addView(header);

        // 01. TEST AREA
        LinearLayout scratchCard = createCardView();
        addCardTitle(scratchCard, "01. LIVE SCRATCHPAD & TEST AREA");
        addCardSubTitle(scratchCard, "Tap inside to test typing, auto-caps & themes.");
        final EditText etTestBox = new EditText(this);
        etTestBox.setTag(0x7f0b0002, "Tap here to type and test...");
        etTestBox.setHint(tr("Tap here to type and test..."));
        etTestBox.setHintTextColor(Color.GRAY);
        etTestBox.setTextColor(themeText);
        etTestBox.setTextSize(15);
        etTestBox.setPadding(24, 24, 24, 24);
        GradientDrawable testBoxBg = new GradientDrawable();
        testBoxBg.setColor(isSystemDark ? Color.parseColor("#1A1A1E") : Color.parseColor("#EAEAEF"));
        testBoxBg.setCornerRadius(12);
        testBoxBg.setStroke(1, themeBorder);
        etTestBox.setBackground(testBoxBg);
        etTestBox.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    v.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, InputMethodManager.HIDE_IMPLICIT_ONLY);
                }
                return false;
            }
        });
        scratchCard.addView(etTestBox);
        layout.addView(scratchCard);

        // 02. SYSTEM ACTIVATION & SETUP
        LinearLayout setupCard = createCardView();
        addCardTitle(setupCard, "02. SYSTEM ACTIVATION & SETUP");
        addCardSubTitle(setupCard, "Enable Nothing Keyboard in Android settings and switch to it as your default keyboard.");

        Button btnEnable = createActionButton("1. ACTIVATE IN INPUT SETTINGS", false);
        btnEnable.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); }
        });

        Button btnSelect = createActionButton("2. SELECT / SWITCH DEFAULT KEYBOARD", true);
        btnSelect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showInputMethodPicker();
            }
        });
        setupCard.addView(btnEnable);
        setupCard.addView(btnSelect);
        layout.addView(setupCard);

        // 03. THEMES & COLORWAYS
        LinearLayout themeMasterCard = createCardView();
        addCardTitle(themeMasterCard, "03. THEMES & COLORWAYS");
        addCardSubTitle(themeMasterCard, "Adaptive Mode & Custom Photo Background");

        LinearLayout customRow = new LinearLayout(this);
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        crLp.setMargins(0, 6, 0, 8);
        customRow.setLayoutParams(crLp);

        String currentTheme = prefs.getString("selected_theme", "default");

        FrameLayout defaultTile = new FrameLayout(this);
        GradientDrawable defBg = new GradientDrawable();
        defBg.setColor(isSystemDark ? Color.parseColor("#18181B") : Color.parseColor("#ECECF0"));
        defBg.setCornerRadius(18);
        defBg.setStroke("default".equals(currentTheme) ? 3 : 1, "default".equals(currentTheme) ? themeAccent : themeBorder);
        defaultTile.setBackground(defBg);

        TextView tvDef = new TextView(this);
        tvDef.setText("SYSTEM\nDEFAULT");
        tvDef.setTextSize(10);
        tvDef.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvDef.setTextColor(themeText);
        tvDef.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams defLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        defLp.gravity = Gravity.CENTER;
        defaultTile.addView(tvDef, defLp);

        LinearLayout.LayoutParams defParams = new LinearLayout.LayoutParams(0, 120, 1.0f);
        defParams.setMargins(6, 4, 6, 4);
        defaultTile.setLayoutParams(defParams);
        defaultTile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putString("selected_theme", "default").apply();
                refreshMainUiLanguage();
                Toast.makeText(MainActivity.this, "System Default Applied", Toast.LENGTH_SHORT).show();
            }
        });
        customRow.addView(defaultTile);

        FrameLayout addTile = new FrameLayout(this);
        GradientDrawable addTileBg = new GradientDrawable();
        addTileBg.setColor(isSystemDark ? Color.parseColor("#18181B") : Color.parseColor("#ECECF0"));
        addTileBg.setCornerRadius(18);
        addTileBg.setStroke("custom".equals(currentTheme) ? 3 : 1, "custom".equals(currentTheme) ? themeAccent : themeBorder);
        addTile.setBackground(addTileBg);

        TextView tvPlus = new TextView(this);
        tvPlus.setText("+ CUSTOM\nPHOTO");
        tvPlus.setTextSize(10);
        tvPlus.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvPlus.setTextColor(themeAccent);
        tvPlus.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams plusLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plusLp.gravity = Gravity.CENTER;
        addTile.addView(tvPlus, plusLp);

        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, 120, 1.0f);
        addParams.setMargins(6, 4, 6, 4);
        addTile.setLayoutParams(addParams);
        addTile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent pickIntent = new Intent(Intent.ACTION_GET_CONTENT);
                pickIntent.setType("image/*");
                startActivityForResult(Intent.createChooser(pickIntent, "Select Wallpaper"), REQ_PICK_IMAGE);
            }
        });
        customRow.addView(addTile);
        themeMasterCard.addView(customRow);

        addCardSubTitle(themeMasterCard, "Preset Colorways (Tap to Preview & Apply)");
        java.util.List<String[]> lightList = new java.util.ArrayList<>();
        java.util.List<String[]> darkList = new java.util.ArrayList<>();
        for (String[] tp : THEME_PRESETS) {
            String k = tp[1];
            if ("light".equals(k) || "paper".equals(k) || "ivory".equals(k) || "cream".equals(k) ||
                "lavender".equals(k) || "mist".equals(k) || "peach".equals(k) || "daymint".equals(k) || "silver".equals(k)) {
                lightList.add(tp);
            } else {
                darkList.add(tp);
            }
        }
        java.util.List<String[]> orderedPresets = new java.util.ArrayList<>();
        if (isSystemDark) {
            orderedPresets.addAll(lightList);
            orderedPresets.addAll(darkList);
        } else {
            orderedPresets.addAll(darkList);
            orderedPresets.addAll(lightList);
        }
        final String[][] ACTIVE_THEMES = orderedPresets.toArray(new String[0][]);
        for (int i = 0; i < ACTIVE_THEMES.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);

            final String[] t1 = ACTIVE_THEMES[i];
            View tile1 = createThemeSwatchCard(t1[0], t1[2], t1[3], t1[4], t1[5], currentTheme.equals(t1[1]));
            tile1.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showThemePreviewDialog(t1[0], t1[1], t1[2], t1[3], t1[4], t1[5]);
                }
            });
            row.addView(tile1);

            if (i + 1 < ACTIVE_THEMES.length) {
                final String[] t2 = ACTIVE_THEMES[i + 1];
                View tile2 = createThemeSwatchCard(t2[0], t2[2], t2[3], t2[4], t2[5], currentTheme.equals(t2[1]));
                tile2.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showThemePreviewDialog(t2[0], t2[1], t2[2], t2[3], t2[4], t2[5]);
                    }
                });
                row.addView(tile2);
            }
            themeMasterCard.addView(row);
        }
        layout.addView(themeMasterCard);

        // 04. ACTION KEY CUSTOMIZATION
        LinearLayout actionCard = createCardView();
        addCardTitle(actionCard, "04. ACTION KEY CUSTOMIZATION");

        String[][] colorOptions = {
            {"Nothing Red", "#D71921"},
            {"Transparent", "transparent"},
            {"Dark Crimson", "#800020"},
            {"Charcoal", "#1E1E22"},
            {"Deep Charcoal", "#121214"},
            {"Pitch Black", "#000000"},
            {"Electric Cyan", "#00E5FF"},
            {"Toxic Lime", "#AEEA00"},
            {"Amber Glow", "#FFB300"},
            {"Deep Violet", "#D500F9"},
            {"Royal Blue", "#2979FF"},
            {"Pure White", "#FFFFFF"}
        };

        addCardSubTitle(actionCard, "Enter Button Color");
        HorizontalScrollView actionScroll = new HorizontalScrollView(this);
        actionScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] c : colorOptions) {
            Button chip = createColorSwatchChip(c[0], c[1], prefs.getString("accent_color", "#D71921").equalsIgnoreCase(c[1]));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("accent_color", c[1]).apply();
                    updateColorSwatchRow(actionRow, (Button) v);
                    Toast.makeText(MainActivity.this, "Enter: " + c[0] + " Applied", Toast.LENGTH_SHORT).show();
                }
            });
            actionRow.addView(chip);
        }
        actionScroll.addView(actionRow);
        actionCard.addView(actionScroll);

        addCardSubTitle(actionCard, "Shift Key Color");
        HorizontalScrollView shiftScroll = new HorizontalScrollView(this);
        shiftScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout shiftRow = new LinearLayout(this);
        shiftRow.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] c : colorOptions) {
            Button chip = createColorSwatchChip(c[0], c[1], prefs.getString("shift_key_color", "default").equalsIgnoreCase(c[1]));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("shift_key_color", c[1]).apply();
                    updateColorSwatchRow(shiftRow, (Button) v);
                }
            });
            shiftRow.addView(chip);
        }
        shiftScroll.addView(shiftRow);
        actionCard.addView(shiftScroll);

        addCardSubTitle(actionCard, "Delete Button Background Color");
        HorizontalScrollView delBgScroll = new HorizontalScrollView(this);
        delBgScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout delBgRow = new LinearLayout(this);
        delBgRow.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] c : colorOptions) {
            Button chip = createColorSwatchChip(c[0], c[1], prefs.getString("del_key_bg", "default").equalsIgnoreCase(c[1]));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("del_key_bg", c[1]).apply();
                    updateColorSwatchRow(delBgRow, (Button) v);
                }
            });
            delBgRow.addView(chip);
        }
        delBgScroll.addView(delBgRow);
        actionCard.addView(delBgScroll);

        addCardSubTitle(actionCard, "Delete Symbol Color");
        HorizontalScrollView delSymScroll = new HorizontalScrollView(this);
        delSymScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout delSymRow = new LinearLayout(this);
        delSymRow.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] c : colorOptions) {
            Button chip = createColorSwatchChip(c[0], c[1], prefs.getString("del_symbol_color", "#D71921").equalsIgnoreCase(c[1]));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("del_symbol_color", c[1]).apply();
                    updateColorSwatchRow(delSymRow, (Button) v);
                }
            });
            delSymRow.addView(chip);
        }
        delSymScroll.addView(delSymRow);
        actionCard.addView(delSymScroll);

        Button btnResetActionKeys = createActionButton("RESET ACTION KEYS TO DEFAULT", false);
        btnResetActionKeys.setTextColor(themeAccent);
        btnResetActionKeys.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit()
                    .putString("accent_color", "#D71921")
                    .putString("shift_key_color", "default")
                    .putString("del_key_bg", "default")
                    .putString("del_symbol_color", "#D71921")
                    .apply();
                refreshMainUiLanguage();
                Toast.makeText(MainActivity.this, "Action Keys Reset to Default", Toast.LENGTH_SHORT).show();
            }
        });
        actionCard.addView(btnResetActionKeys);
        layout.addView(actionCard);

        // 05. KEYBOARD GEOMETRY & SIZING
        LinearLayout geometryCard = createCardView();
        addCardTitle(geometryCard, "05. KEYBOARD GEOMETRY & SIZING");

        final HorizontalScrollView strokeScroll = new HorizontalScrollView(this);
        strokeScroll.setHorizontalScrollBarEnabled(false);
        strokeScroll.setVisibility(prefs.getBoolean("key_borders", false) ? View.VISIBLE : View.GONE);

        geometryCard.addView(createToggleRow("Key Borders & Outline", "key_borders", false, new OnToggleChangedListener() {
            @Override
            public void onToggle(boolean isOn) {
                strokeScroll.setVisibility(isOn ? View.VISIBLE : View.GONE);
            }
        }));

        final LinearLayout strokeRow = new LinearLayout(this);
        strokeRow.setOrientation(LinearLayout.HORIZONTAL);
        int curStroke = prefs.getInt("key_stroke_width", 1);
        String[][] strokeOpts = {{"Thin (1px)", "1"}, {"Medium (2px)", "2"}, {"Thick (3px)", "3"}};
        for (final String[] opt : strokeOpts) {
            final Button b = createStandardChip(opt[0], curStroke == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("key_stroke_width", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(strokeRow, b);
                }
            });
            strokeRow.addView(b);
        }
        strokeScroll.addView(strokeRow);
        geometryCard.addView(strokeScroll);

        addCardSubTitle(geometryCard, "Key Height Profile");
        HorizontalScrollView heightScroll = new HorizontalScrollView(this);
        heightScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout heightRow = new LinearLayout(this);
        heightRow.setOrientation(LinearLayout.HORIZONTAL);
        int curHeight = prefs.getInt("key_height", 130);
        String[][] heightOpts = {
            {"105 Square", "105"}, {"110 Slim", "110"}, {"Compact (120)", "120"},
            {"Balanced (125)", "125"}, {"130 Medium", "130"}, {"Standard (140)", "140"},
            {"150 Comfort", "150"}, {"Tall (160)", "160"}, {"Giant (180)", "180"}
        };
        for (final String[] opt : heightOpts) {
            final Button b = createStandardChip(opt[0], curHeight == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("key_height", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(heightRow, b);
                }
            });
            heightRow.addView(b);
        }
        heightScroll.addView(heightRow);
        geometryCard.addView(heightScroll);

        addCardSubTitle(geometryCard, "Key Density (Full Transparent to Dark Solid)");
        HorizontalScrollView densityScroll = new HorizontalScrollView(this);
        densityScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout densityRow = new LinearLayout(this);
        densityRow.setOrientation(LinearLayout.HORIZONTAL);
        float curAlpha = prefs.getFloat("key_density_alpha", 1.0f);
        String[][] densityOpts = {{"Transparent (0%)", "0.0"}, {"Glass (30%)", "0.3"}, {"Frosted (70%)", "0.7"}, {"Dark Solid (100%)", "1.0"}};
        for (final String[] opt : densityOpts) {
            final Button b = createStandardChip(opt[0], Math.abs(curAlpha - Float.parseFloat(opt[1])) < 0.05f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putFloat("key_density_alpha", Float.parseFloat(opt[1])).apply();
                    updateChipRowSelection(densityRow, b);
                }
            });
            densityRow.addView(b);
        }
        densityScroll.addView(densityRow);
        geometryCard.addView(densityScroll);

        addCardSubTitle(geometryCard, "Horizontal Key Gap (Column Spacing)");
        HorizontalScrollView gapHScroll = new HorizontalScrollView(this);
        gapHScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout gapHRow = new LinearLayout(this);
        gapHRow.setOrientation(LinearLayout.HORIZONTAL);
        int curGapH = prefs.getInt("key_spacing_h", 10);
        String[][] gapOpts = {{"Dense (2px)", "2"}, {"Compact (4px)", "4"}, {"Standard (6px)", "6"}, {"Spacious (8px)", "8"}, {"Wide (10px)", "10"}, {"Extra Wide (12px)", "12"}};
        for (final String[] opt : gapOpts) {
            final Button b = createStandardChip(opt[0], curGapH == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("key_spacing_h", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(gapHRow, b);
                }
            });
            gapHRow.addView(b);
        }
        gapHScroll.addView(gapHRow);
        geometryCard.addView(gapHScroll);

        addCardSubTitle(geometryCard, "Vertical Key Gap (Row Spacing)");
        HorizontalScrollView gapVScroll = new HorizontalScrollView(this);
        gapVScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout gapVRow = new LinearLayout(this);
        gapVRow.setOrientation(LinearLayout.HORIZONTAL);
        int curGapV = prefs.getInt("key_spacing_v", 10);
        for (final String[] opt : gapOpts) {
            final Button b = createStandardChip(opt[0], curGapV == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("key_spacing_v", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(gapVRow, b);
                }
            });
            gapVRow.addView(b);
        }
        gapVScroll.addView(gapVRow);
        geometryCard.addView(gapVScroll);

        addCardSubTitle(geometryCard, "Special Characters & Corner Hint Size");
        HorizontalScrollView hintScroll = new HorizontalScrollView(this);
        hintScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout hintRow = new LinearLayout(this);
        hintRow.setOrientation(LinearLayout.HORIZONTAL);
        int curHintSize = prefs.getInt("hint_font_size", 12);
        String[][] hintOpts = {{"Tiny (8sp)", "8"}, {"Normal (10sp)", "10"}, {"Large (12sp)", "12"}, {"XL (14sp)", "14"}};
        for (final String[] opt : hintOpts) {
            final Button b = createStandardChip(opt[0], curHintSize == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("hint_font_size", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(hintRow, b);
                }
            });
            hintRow.addView(b);
        }
        hintScroll.addView(hintRow);
        geometryCard.addView(hintScroll);

        addCardSubTitle(geometryCard, "One-Handed Ergonomic Mode");
        HorizontalScrollView oneHandScroll = new HorizontalScrollView(this);
        oneHandScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout oneHandRow = new LinearLayout(this);
        oneHandRow.setOrientation(LinearLayout.HORIZONTAL);
        String curOneHand = prefs.getString("one_handed_mode", "off");
        String[][] oneHandOpts = {{"Off (Full)", "off"}, {"Left Hand", "left"}, {"Right Hand", "right"}};
        for (final String[] opt : oneHandOpts) {
            final Button b = createStandardChip(opt[0], curOneHand.equals(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("one_handed_mode", opt[1]).apply();
                    updateChipRowSelection(oneHandRow, b);
                    Toast.makeText(MainActivity.this, "Ergonomic Mode: " + opt[0], Toast.LENGTH_SHORT).show();
                }
            });
            oneHandRow.addView(b);
        }
        oneHandScroll.addView(oneHandRow);
        geometryCard.addView(oneHandScroll);
        layout.addView(geometryCard);

        // 06. TYPOGRAPHY & KEY SHAPES
        LinearLayout typoCard = createCardView();
        addCardTitle(typoCard, "06. TYPOGRAPHY & KEY SHAPES");

        addCardSubTitle(typoCard, "Key Letters / Font Color Options");
        HorizontalScrollView letterColorScroll = new HorizontalScrollView(this);
        letterColorScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout letterColorRow = new LinearLayout(this);
        letterColorRow.setOrientation(LinearLayout.HORIZONTAL);

        String[][] letterColors = {
            {"Default Adaptive", "default"},
            {"Pure White", "#FFFFFF"},
            {"Pitch Black", "#000000"},
            {"Nothing Red", "#D71921"},
            {"Electric Cyan", "#00E5FF"},
            {"Toxic Lime", "#AEEA00"},
            {"Amber Glow", "#FFB300"},
            {"Deep Violet", "#D500F9"},
            {"Royal Blue", "#2979FF"},
            {"Charcoal", "#1E1E22"}
        };

        for (final String[] lc : letterColors) {
            Button chip = createColorSwatchChip(lc[0], lc[1], prefs.getString("letter_color", "default").equalsIgnoreCase(lc[1]));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("letter_color", lc[1]).apply();
                    updateColorSwatchRow(letterColorRow, (Button) v);
                    Toast.makeText(MainActivity.this, "Letters: " + lc[0] + " Applied", Toast.LENGTH_SHORT).show();
                }
            });
            letterColorRow.addView(chip);
        }
        letterColorScroll.addView(letterColorRow);
        typoCard.addView(letterColorScroll);

        addCardSubTitle(typoCard, "Key Shapes (12 Shapes)");
        HorizontalScrollView shapeScroll = new HorizontalScrollView(this);
        shapeScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout shapeRow = new LinearLayout(this);
        shapeRow.setOrientation(LinearLayout.HORIZONTAL);

        String[][] shapes = {
            {"Rounded", "round"},
            {"Sharp", "sharp"},
            {"Pill", "pill"},
            {"Deep Round", "deep20"},
            {"Squircle", "squircle"},
            {"Stadium", "stadium"},
            {"Circle", "circle"},
            {"❤ Heart", "heart"},
            {"◆ Diamond", "diamond"},
            {"⬡ Hexagon", "hexagon"},
            {"🍃 Leaf", "leaf"},
            {"⬓ Bevel", "bevel"}
        };

        for (final String[] s : shapes) {
            final Button btnS = createStandardChip(s[0], prefs.getString("key_shape", "pill").equals(s[1]));
            btnS.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString("key_shape", s[1]).apply();
                    updateChipRowSelection(shapeRow, btnS);
                    Toast.makeText(MainActivity.this, "Shape: " + s[0] + " Applied", Toast.LENGTH_SHORT).show();
                }
            });
            shapeRow.addView(btnS);
        }
        shapeScroll.addView(shapeRow);
        typoCard.addView(shapeScroll);

        addCardSubTitle(typoCard, "Key Label Font Sizing");
        HorizontalScrollView labelSizeScroll = new HorizontalScrollView(this);
        labelSizeScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout letterSizeRow = new LinearLayout(this);
        letterSizeRow.setOrientation(LinearLayout.HORIZONTAL);
        int curFontSize = prefs.getInt("font_size", 23);
        String[][] fontSizes = {{"Tiny (12sp)", "12"}, {"Small (15sp)", "15"}, {"Med (17sp)", "17"}, {"Large (20sp)", "20"}, {"XL (23sp)", "23"}};
        for (final String[] fs : fontSizes) {
            final Button b = createStandardChip(fs[0], curFontSize == Integer.parseInt(fs[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("font_size", Integer.parseInt(fs[1])).apply();
                    updateChipRowSelection(letterSizeRow, b);
                }
            });
            letterSizeRow.addView(b);
        }
        labelSizeScroll.addView(letterSizeRow);
        typoCard.addView(labelSizeScroll);

        addCardSubTitle(typoCard, "Font Styles");
        HorizontalScrollView fontScroll = new HorizontalScrollView(this);
        fontScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout fontRow = new LinearLayout(this);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);

        String[][] fonts = {
            {"NDot Matrix", "dot"},
            {"𝚂𝚒𝚖𝚙𝚕𝚎", "simple"},
            {"Ⓒⓘⓡⓒⓛⓔⓓ", "circled_dot"},
            {"⠃⠗⠁⠊⠇⠇⠑", "braille"},
            {"Monospace", "mono"},
            {"Sans-Serif", "sans"},
            {"Serif Classic", "serif"},
            {"Bold Sans", "bold_sans"},
            {"𝒞𝒶𝓈𝓊𝒶𝓁", "casual"},
            {"𝔊𝔬𝔱𝔥𝔦𝔠", "gothic"},
            {"𝔻𝕠𝕦𝕓𝕝𝕖", "double_struck"},
            {"𝑩𝒐𝒍𝒅 𝑰𝒕𝒂𝒍𝒊𝒄", "bold_italic"},
            {"Ｆｕｌｌｗｉｄｔｈ", "fullwidth"},
            {"ꜱᴍᴀʟʟ ᴄᴀᴘꜱ", "small_caps"},
            {"🅂🅀🅄🄰🅁🄴🄳", "squared"}
        };

        final LinearLayout dotoWeightBox = new LinearLayout(this);
        dotoWeightBox.setOrientation(LinearLayout.VERTICAL);
        dotoWeightBox.setVisibility("dot".equals(prefs.getString("font_style", "dot")) ? View.VISIBLE : View.GONE);
        final Button[] dotChipRef = new Button[1];
        for (final String[] f : fonts) {
            final Button btnF = createStandardChip(f[0], prefs.getString("font_style", "dot").equals(f[1]));
            btnF.setTag(0x7f0b0003, Boolean.TRUE);
            if ("dot".equals(f[1])) {
                dotChipRef[0] = btnF;
                btnF.setTypeface(loadDotoTypeface(prefs.getInt("doto_weight", 600)));
            } else if ("mono".equals(f[1])) {
                btnF.setTypeface(Typeface.MONOSPACE);
            } else if ("sans".equals(f[1])) {
                btnF.setTypeface(Typeface.SANS_SERIF);
            } else if ("serif".equals(f[1])) {
                btnF.setTypeface(Typeface.SERIF);
            } else if ("bold_sans".equals(f[1])) {
                btnF.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            } else if ("casual".equals(f[1])) {
                btnF.setTypeface(Typeface.create("casual", Typeface.NORMAL));
            }
            btnF.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String syncedApkFont = ("dot".equals(f[1]) || "simple".equals(f[1]) || "mono".equals(f[1]) || "sans".equals(f[1]) || "serif".equals(f[1]) || "bold_sans".equals(f[1]) || "casual".equals(f[1]) || "bold_italic".equals(f[1])) ? f[1] : "sans";
                    prefs.edit().putString("font_style", f[1]).putString("apk_font_style", syncedApkFont).apply();
                    applyApkFontStyle(syncedApkFont);
                    applyFontToViewTree(getWindow().getDecorView().getRootView());
                    updateChipRowSelection(fontRow, btnF);
                    dotoWeightBox.setVisibility("dot".equals(f[1]) ? View.VISIBLE : View.GONE);
                    Toast.makeText(MainActivity.this, f[0] + " Applied", Toast.LENGTH_SHORT).show();
                }
            });
            fontRow.addView(btnF);
        }
        fontScroll.addView(fontRow);
        typoCard.addView(fontScroll);


        final Button[] dotoRoundBtns = new Button[2];
        final int[] dotoRoundVals = {100, 0};
        final String[][] dotoWeights = {
                {"Thin (100)", "100"},
                {"ExtraLight (200)", "200"},
                {"Light (300)", "300"},
                {"Regular (400)", "400"},
                {"Medium (500)", "500"},
                {"SemiBold (600)", "600"},
                {"Bold (700)", "700"},
                {"ExtraBold (800)", "800"},
                {"Black (900)", "900"}
        };
        final Button[] dotoWeightBtns = new Button[dotoWeights.length];

        addCardSubTitle(dotoWeightBox, "Doto Dot Style");
        HorizontalScrollView dotoRoundScroll = new HorizontalScrollView(this);
        dotoRoundScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout dotoRoundRow = new LinearLayout(this);
        dotoRoundRow.setOrientation(LinearLayout.HORIZONTAL);
        int curDotoRound = prefs.getInt("doto_round", 100);
        int initDotoWeight = prefs.getInt("doto_weight", 600);
        String[][] dotoRounds = {
                {"Circular Dots", "100"},
                {"Square Dots", "0"}
        };
        for (int ri = 0; ri < dotoRounds.length; ri++) {
            final String rLabel = dotoRounds[ri][0];
            final int rVal = Integer.parseInt(dotoRounds[ri][1]);
            final Button btnR = createStandardChip(rLabel, curDotoRound == rVal);
            dotoRoundBtns[ri] = btnR;
            btnR.setTag(0x7f0b0003, Boolean.TRUE);
            btnR.setTypeface(loadDotoTypeface(initDotoWeight, rVal));
            btnR.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("doto_round", rVal).apply();
                    int curW = prefs.getInt("doto_weight", 600);
                    applyApkFontStyle("dot");
                    applyFontToViewTree(getWindow().getDecorView().getRootView());
                    if (dotChipRef[0] != null) dotChipRef[0].setTypeface(loadDotoTypeface(curW, rVal));
                    for (int wi = 0; wi < dotoWeightBtns.length; wi++) {
                        if (dotoWeightBtns[wi] != null) {
                            dotoWeightBtns[wi].setTypeface(loadDotoTypeface(Integer.parseInt(dotoWeights[wi][1]), rVal));
                        }
                    }
                    updateChipRowSelection(dotoRoundRow, btnR);
                    Toast.makeText(MainActivity.this, "Doto: " + rLabel, Toast.LENGTH_SHORT).show();
                }
            });
            dotoRoundRow.addView(btnR);
        }
        dotoRoundScroll.addView(dotoRoundRow);
        dotoWeightBox.addView(dotoRoundScroll);

        addCardSubTitle(dotoWeightBox, "Doto Weight (Lighter to Heavier)");
        HorizontalScrollView dotoWeightScroll = new HorizontalScrollView(this);
        dotoWeightScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout dotoWeightRow = new LinearLayout(this);
        dotoWeightRow.setOrientation(LinearLayout.HORIZONTAL);
        int curDotoWeight = prefs.getInt("doto_weight", 600);
        for (int wi = 0; wi < dotoWeights.length; wi++) {
            final String wLabel = dotoWeights[wi][0];
            final int wVal = Integer.parseInt(dotoWeights[wi][1]);
            final Button btnW = createStandardChip(wLabel, curDotoWeight == wVal);
            dotoWeightBtns[wi] = btnW;
            btnW.setTag(0x7f0b0003, Boolean.TRUE);
            btnW.setTypeface(loadDotoTypeface(wVal, curDotoRound));
            btnW.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("doto_weight", wVal).apply();
                    int curR = prefs.getInt("doto_round", 100);
                    applyApkFontStyle("dot");
                    applyFontToViewTree(getWindow().getDecorView().getRootView());
                    if (dotChipRef[0] != null) dotChipRef[0].setTypeface(loadDotoTypeface(wVal, curR));
                    for (int ri = 0; ri < dotoRoundBtns.length; ri++) {
                        if (dotoRoundBtns[ri] != null) {
                            dotoRoundBtns[ri].setTypeface(loadDotoTypeface(wVal, dotoRoundVals[ri]));
                        }
                    }
                    updateChipRowSelection(dotoWeightRow, btnW);
                    Toast.makeText(MainActivity.this, "Doto Weight: " + wLabel, Toast.LENGTH_SHORT).show();
                }
            });
            dotoWeightRow.addView(btnW);
        }
        dotoWeightScroll.addView(dotoWeightRow);
        dotoWeightBox.addView(dotoWeightScroll);
        typoCard.addView(dotoWeightBox);
        typoCard.addView(createToggleRow("Send Text in Selected Font", "send_styled_font", true, null));
        layout.addView(typoCard);

        // 07. KEYBOARD DYNAMICS
        LinearLayout emojiPrefCard = createCardView();
        addCardTitle(emojiPrefCard, "07. KEYBOARD DYNAMICS");

        boolean curDyn = prefs.getBoolean("dynamic_recent_emoji", true);
        final EditText etLockedEmoji = new EditText(this);
        etLockedEmoji.setTag(0x7f0b0002, "Type custom emoji to lock (shown when OFF)");
        etLockedEmoji.setHint(tr("Type custom emoji to lock (shown when OFF)"));
        etLockedEmoji.setTextColor(themeText);
        etLockedEmoji.setHintTextColor(Color.GRAY);
        etLockedEmoji.setText(prefs.getString("locked_emoji", "☺"));
        etLockedEmoji.setVisibility(curDyn ? View.GONE : View.VISIBLE);

        emojiPrefCard.addView(createToggleRow("Dynamic Recent Emoji", "dynamic_recent_emoji", true, new OnToggleChangedListener() {
            @Override
            public void onToggle(boolean isOn) {
                etLockedEmoji.setVisibility(isOn ? View.GONE : View.VISIBLE);
            }
        }));
        emojiPrefCard.addView(etLockedEmoji);

        etLockedEmoji.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                prefs.edit().putString("locked_emoji", s.toString().trim()).apply();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        emojiPrefCard.addView(createToggleRow("Top Number Row", "show_number_row", true, null));
        emojiPrefCard.addView(createToggleRow("Show Comma Key (,)", "show_comma_button", true, null));
        emojiPrefCard.addView(createToggleRow("Keyboard Bar Icons", "show_bar_icons", true, null));

        final LinearLayout emojiSizeBox = new LinearLayout(this);
        emojiSizeBox.setOrientation(LinearLayout.VERTICAL);
        emojiSizeBox.setVisibility(prefs.getBoolean("show_emoji_button", true) ? View.VISIBLE : View.GONE);
        addCardSubTitle(emojiSizeBox, "Emoji Size Adjustment");
        HorizontalScrollView emojiSizeScroll = new HorizontalScrollView(this);
        emojiSizeScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout emojiSizeRow = new LinearLayout(this);
        emojiSizeRow.setOrientation(LinearLayout.HORIZONTAL);
        int curEmojiSize = prefs.getInt("emoji_font_size", 28);
        String[][] emojiSizeOpts = {{"Small (18sp)", "18"}, {"Normal (24sp)", "24"}, {"Large (28sp)", "28"}, {"XL (32sp)", "32"}};
        for (final String[] opt : emojiSizeOpts) {
            final Button b = createStandardChip(opt[0], curEmojiSize == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("emoji_font_size", Integer.parseInt(opt[1])).apply();
                    updateChipRowSelection(emojiSizeRow, b);
                }
            });
            emojiSizeRow.addView(b);
        }
        emojiSizeScroll.addView(emojiSizeRow);
        emojiSizeBox.addView(emojiSizeScroll);

        emojiPrefCard.addView(createToggleRow("Show Emoji Key", "show_emoji_button", true, new OnToggleChangedListener() {
            @Override
            public void onToggle(boolean isOn) {
                emojiSizeBox.setVisibility(isOn ? View.VISIBLE : View.GONE);
            }
        }));
        emojiPrefCard.addView(emojiSizeBox);
        layout.addView(emojiPrefCard);

        // 08. AUDIO & HAPTIC FEEDBACK
        LinearLayout audioCard = createCardView();
        addCardTitle(audioCard, "08. AUDIO & HAPTIC FEEDBACK");

        audioCard.addView(createToggleRow("Keypress Audio Sound", "sound_enabled", false, null));

        addCardSubTitle(audioCard, "Key Sound Volume");
        SeekBar volumeBar = new SeekBar(this);
        volumeBar.setMax(100);
        volumeBar.setProgress((int)(prefs.getFloat("sound_volume", 0.6f) * 100));
        volumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean b) { prefs.edit().putFloat("sound_volume", p / 100.0f).apply(); }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        audioCard.addView(volumeBar);

        boolean curVibeOn = prefs.getBoolean("vibe_enabled", false);
        final HorizontalScrollView hapticScroll = new HorizontalScrollView(this);
        hapticScroll.setHorizontalScrollBarEnabled(false);
        hapticScroll.setVisibility(curVibeOn ? View.VISIBLE : View.GONE);

        audioCard.addView(createToggleRow("Haptic Vibration", "vibe_enabled", curVibeOn, new OnToggleChangedListener() {
            @Override
            public void onToggle(boolean isOn) {
                hapticScroll.setVisibility(isOn ? View.VISIBLE : View.GONE);
                if (isOn && prefs.getInt("vibe_time", 35) <= 0) {
                    prefs.edit().putInt("vibe_time", 35).apply();
                }
            }
        }));

        final LinearLayout hapticRow = new LinearLayout(this);
        hapticRow.setOrientation(LinearLayout.HORIZONTAL);
        int curVibe = prefs.getInt("vibe_time", 35);
        if (curVibe <= 0) curVibe = 35;
        String[][] vibeOpts = {{"Soft (20ms)", "20"}, {"Standard (35ms)", "35"}, {"Firm (55ms)", "55"}};
        for (final String[] opt : vibeOpts) {
            final Button b = createStandardChip(opt[0], curVibe == Integer.parseInt(opt[1]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int t = Integer.parseInt(opt[1]);
                    prefs.edit().putInt("vibe_time", t).apply();
                    updateChipRowSelection(hapticRow, b);
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                    if (vib != null && vib.hasVibrator() && t > 0) {
                        try {
                            if (Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createOneShot(t, 255));
                            else vib.vibrate(t);
                        } catch (Exception ignored) {}
                    }
                }
            });
            hapticRow.addView(b);
        }
        hapticScroll.addView(hapticRow);
        audioCard.addView(hapticScroll);
        layout.addView(audioCard);

        // 09. GLOBAL LANGUAGES (100+ ENGINE)
        LinearLayout langCard = createCardView();
        addCardTitle(langCard, "09. GLOBAL LANGUAGES");
        String savedLangs = prefs.getString("active_languages", "mr,en,hi");
        final TextView tvCurrentLangs = new TextView(this);
        tvCurrentLangs.setText("ACTIVE SLOTS: " + savedLangs.toUpperCase().replace(",", "  •  "));
        tvCurrentLangs.setTextColor(themeText);
        tvCurrentLangs.setTextSize(12);
        tvCurrentLangs.setTypeface(Typeface.MONOSPACE);
        tvCurrentLangs.setPadding(4, 0, 4, 16);
        langCard.addView(tvCurrentLangs);

        Button btnManageLangs = createActionButton("MANAGE 3 KEYBOARD SLOTS (100+)", true);
        btnManageLangs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openLanguagesFullscreenWindow(tvCurrentLangs); }
        });
        langCard.addView(btnManageLangs);
        layout.addView(langCard);

        // 10. RESET ALL DEFAULTS
        LinearLayout bottomToolsCard = createCardView();
        addCardTitle(bottomToolsCard, "10. RESET TO DEFAULTS");

        Button btnResetDefaults = createActionButton("RESET ALL DEFAULTS", false);
        btnResetDefaults.setTextColor(themeAccent);
        btnResetDefaults.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String _keepCurLang = prefs.getString("current_language", null);
                String _keepActiveLangs = prefs.getString("active_languages", null);
                String _keepImeLang = prefs.getString("ime_active_language", null);
                android.content.SharedPreferences.Editor _resetEd = prefs.edit()
                    .clear()
                                    .putBoolean("first_launch_lang_done", true)
                        ;
                if (_keepCurLang != null) _resetEd.putString("current_language", _keepCurLang);
                if (_keepActiveLangs != null) _resetEd.putString("active_languages", _keepActiveLangs);
                if (_keepImeLang != null) _resetEd.putString("ime_active_language", _keepImeLang);
                _resetEd.apply();
                setLauncherIconAlias(".IconNothingKb");
                applyApkFontStyle("dot");
                refreshMainUiLanguage();
                Toast.makeText(MainActivity.this, "All Settings Reset to Defaults", Toast.LENGTH_SHORT).show();
            }
        });
        bottomToolsCard.addView(btnResetDefaults);
        layout.addView(bottomToolsCard);

        TextView tvFooterCredit = new TextView(this);
        tvFooterCredit.setText("build by Blackmail");
        tvFooterCredit.setTextSize(13);
        tvFooterCredit.setTextColor(themeAccent);
        if (dotMatrixFont != null) tvFooterCredit.setTypeface(dotMatrixFont);
        tvFooterCredit.setGravity(Gravity.CENTER);
        tvFooterCredit.setPadding(0, 16, 0, 24);
        layout.addView(tvFooterCredit);

        scroll.addView(layout);
        applyFontToViewTree(scroll);
        return scroll;
    }

    private void showThemePreviewDialog(final String themeName, final String themeKey, final String bgHex, final String keyHex, final String textHex, final String accentHex) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);

        LinearLayout dialogView = new LinearLayout(this);
        dialogView.setOrientation(LinearLayout.VERTICAL);
        dialogView.setPadding(32, 28, 32, 32);

        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(isSystemDark ? Color.parseColor("#141416") : Color.parseColor("#FFFFFF"));
        dBg.setCornerRadii(new float[]{32, 32, 32, 32, 0, 0, 0, 0});
        dialogView.setBackground(dBg);

        TextView tvPreviewHeader = new TextView(this);
        tvPreviewHeader.setText(themeName.toUpperCase());
        tvPreviewHeader.setTextColor(themeText);
        tvPreviewHeader.setTextSize(14);
        if (dotMatrixFont != null) tvPreviewHeader.setTypeface(dotMatrixFont);
        tvPreviewHeader.setPadding(4, 0, 4, 16);
        dialogView.addView(tvPreviewHeader);

        final FrameLayout previewKeyboardCard = new FrameLayout(this);
        GradientDrawable kbBg = new GradientDrawable();
        kbBg.setColor(Color.parseColor(bgHex));
        kbBg.setCornerRadius(20);
        previewKeyboardCard.setBackground(kbBg);

        final LinearLayout mockKeysContainer = new LinearLayout(this);
        mockKeysContainer.setOrientation(LinearLayout.VERTICAL);
        mockKeysContainer.setPadding(12, 16, 12, 16);

        renderMockKeyboard(mockKeysContainer, keyHex, textHex, accentHex);
        previewKeyboardCard.addView(mockKeysContainer);
        dialogView.addView(previewKeyboardCard);

        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, 24, 0, 0);

        Button btnCancel = createStandardChip("Cancel", false);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 95, 1.0f));
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        Button btnApply = createStandardChip("Apply Theme", true);
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0, 95, 1.0f);
        applyLp.setMargins(12, 0, 0, 0);
        btnApply.setLayoutParams(applyLp);
        btnApply.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit()
                    .putString("selected_theme", themeKey)
                    .putString("theme_bg_color", bgHex)
                    .putString("theme_key_color", keyHex)
                    .putString("theme_text_color", textHex)
                    .putString("accent_color", accentHex)
                    .apply();
                dialog.dismiss();
                refreshMainUiLanguage();
                Toast.makeText(MainActivity.this, themeName + " Applied", Toast.LENGTH_SHORT).show();
            }
        });

        actionsRow.addView(btnCancel);
        actionsRow.addView(btnApply);
        dialogView.addView(actionsRow);

        dialog.setContentView(dialogView);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setBackgroundDrawable(new GradientDrawable());
        }
        dialog.show();
    }

    private void renderMockKeyboard(LinearLayout parent, String keyHex, String textHex, String accentHex) {
        parent.removeAllViews();
        String[][] rows = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m"}
        };

        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            if (r == 1) {
                View sp = new View(this);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 0.5f));
                row.addView(sp);
            } else if (r == 2) {
                row.addView(createMockKey("▲", keyHex, textHex, 1.3f));
            }

            for (String ch : rows[r]) {
                row.addView(createMockKey(ch, keyHex, textHex, 1.0f));
            }

            if (r == 1) {
                View sp = new View(this);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 0.5f));
                row.addView(sp);
            } else if (r == 2) {
                row.addView(createMockKey("↵", accentHex, "#FFFFFF", 1.3f));
            }
            parent.addView(row);
        }
    }

    private View createMockKey(String label, String keyBgHex, String textHex, float weight) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(textHex));
        tv.setTextSize(13);
        tv.setGravity(Gravity.CENTER);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(keyBgHex));
        bg.setCornerRadius(10);
        bg.setStroke(1, Color.parseColor("#44888888"));
        tv.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 75, weight);
        lp.setMargins(2, 2, 2, 2);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void showManualCropDialog(final Bitmap fullBitmap) {
        final Dialog cropDialog = new Dialog(this);
        cropDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#101012"));
        root.setPadding(24, 24, 24, 24);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("ADJUST, PAN & ZOOM KEYBOARD WALLPAPER");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(Typeface.MONOSPACE);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 0, 0, 16);
        root.addView(tvTitle);

        final int frameW = 750;
        final int frameH = 460;

        final FrameLayout cropViewport = new FrameLayout(this);
        cropViewport.setLayoutParams(new LinearLayout.LayoutParams(frameW, frameH));
        GradientDrawable viewportBorder = new GradientDrawable();
        viewportBorder.setColor(Color.BLACK);
        viewportBorder.setStroke(2, themeAccent);
        viewportBorder.setCornerRadius(16);
        cropViewport.setBackground(viewportBorder);

        final float[] panX = new float[]{0};
        final float[] panY = new float[]{0};
        final float[] zoomScale = new float[]{1.0f};

        final View cropCanvas = new View(this) {
            private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (fullBitmap != null && !fullBitmap.isRecycled()) {
                    Matrix matrix = new Matrix();
                    float baseScale = Math.max((float) getWidth() / fullBitmap.getWidth(), (float) getHeight() / fullBitmap.getHeight());
                    float currentScale = baseScale * zoomScale[0];
                    matrix.postScale(currentScale, currentScale);
                    matrix.postTranslate(panX[0], panY[0]);
                    canvas.drawBitmap(fullBitmap, matrix, paint);
                }
            }
        };

        cropCanvas.setOnTouchListener(new View.OnTouchListener() {
            private float lastX, lastY;
            private float startDist = 0f;
            private float startZoom = 1.0f;
            private boolean isPinching = false;
            private float getSpacing(MotionEvent e) {
                float dx = e.getX(0) - e.getX(1);
                float dy = e.getY(0) - e.getY(1);
                return (float) Math.sqrt(dx * dx + dy * dy);
            }
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastX = event.getX();
                        lastY = event.getY();
                        isPinching = false;
                        return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (event.getPointerCount() >= 2) {
                            startDist = getSpacing(event);
                            startZoom = zoomScale[0];
                            isPinching = true;
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (isPinching && event.getPointerCount() >= 2) {
                            float newDist = getSpacing(event);
                            if (startDist > 10f) {
                                float scale = startZoom * (newDist / startDist);
                                zoomScale[0] = Math.max(0.5f, Math.min(5.0f, scale));
                                v.invalidate();
                            }
                        } else if (!isPinching && event.getPointerCount() == 1) {
                            panX[0] += event.getX() - lastX;
                            panY[0] += event.getY() - lastY;
                            lastX = event.getX();
                            lastY = event.getY();
                            v.invalidate();
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        if (event.getPointerCount() == 2) {
                            int remIdx = (event.getActionIndex() == 0) ? 1 : 0;
                            lastX = event.getX(remIdx);
                            lastY = event.getY(remIdx);
                            isPinching = false;
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        isPinching = false;
                        return true;
                }
                return false;
            }
        });

        cropViewport.addView(cropCanvas, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(cropViewport);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, 16, 0, 0);

        Button btnCancel = createStandardChip("Cancel", false);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cropDialog.dismiss(); }
        });

        Button btnDone = createStandardChip("Crop & Apply", true);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Bitmap resultBmp = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888);
                    Canvas resultCanvas = new Canvas(resultBmp);
                    Matrix matrix = new Matrix();
                    float baseScale = Math.max((float) frameW / fullBitmap.getWidth(), (float) frameH / fullBitmap.getHeight());
                    float currentScale = baseScale * zoomScale[0];
                    matrix.postScale(currentScale, currentScale);
                    matrix.postTranslate(panX[0], panY[0]);
                    resultCanvas.drawBitmap(fullBitmap, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));

                    File dest = new File(getFilesDir(), "custom_keyboard_bg.jpg");
                    FileOutputStream fos = new FileOutputStream(dest);
                    resultBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                    fos.flush();
                    fos.close();

                    SharedPreferences p = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
                    p.edit().putString("selected_theme", "custom").apply();

                    cropDialog.dismiss();
                    refreshMainUiLanguage();
                    Toast.makeText(MainActivity.this, "Custom Wallpaper Applied", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Cropping error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnDone);
        root.addView(btnRow);

        cropDialog.setContentView(root);
        cropDialog.show();
    }

    private void openLanguagesFullscreenWindow(final TextView tvSlotSummary) {
        final Dialog langDialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final SharedPreferences prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(themeBg);
        root.setPadding(32, 50, 32, 32);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, 0, 0, 16);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("SELECT 3 SLOTS (100+)");
        tvTitle.setTextColor(themeText);
        tvTitle.setTextSize(18);
        if (dotMatrixFont != null) tvTitle.setTypeface(dotMatrixFont);
        topBar.addView(tvTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

        Button btnClose = createStandardChip("Close ✕", false);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                langDialog.dismiss();
                if (tvSlotSummary != null) {
                    String active = prefs.getString("active_languages", "en,mr,hi");
                    tvSlotSummary.setText("ACTIVE SLOTS: " + active.toUpperCase().replace(",", "  •  "));
                }
            }
        });
        topBar.addView(btnClose);
        root.addView(topBar);

        final EditText etSearch = new EditText(this);
        etSearch.setHint("🔍 Search languages, scripts, country flags...");
        etSearch.setHintTextColor(Color.GRAY);
        etSearch.setTextColor(isSystemDark ? Color.WHITE : Color.parseColor("#111111"));
        etSearch.setTextSize(13);
        etSearch.setPadding(20, 20, 20, 20);

        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#EAEAEF"));
        searchBg.setCornerRadius(14);
        searchBg.setStroke(1, themeBorder);
        etSearch.setBackground(searchBg);
        root.addView(etSearch);

        ScrollView langScroll = new ScrollView(this);
        langScroll.setVerticalScrollBarEnabled(true);

        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(0, 16, 0, 20);

        renderLanguageItems(listContainer, prefs, "");
        langScroll.addView(listContainer);

        root.addView(langScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderLanguageItems(listContainer, prefs, s.toString().trim().toLowerCase());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        langDialog.setContentView(root);
        langDialog.show();
    }

    private void renderLanguageItems(final LinearLayout container, final SharedPreferences prefs, final String filter) {
        container.removeAllViews();
        String savedLangs = prefs.getString("active_languages", "en,mr,hi");
        final List<String> selectedLangs = new ArrayList<>(Arrays.asList(savedLangs.split(",")));

        for (final String[] lang : EXPANDED_LANGUAGES) {
            final String name = lang[0];
            final String code = lang[1];
            final String flag = lang[2];
            final String script = lang[3];

            String q = (filter == null) ? "" : filter.trim().toLowerCase();
            if (!q.isEmpty() && !name.toLowerCase().contains(q) && !script.toLowerCase().contains(q) && !code.toLowerCase().contains(q) && !flag.contains(q)) {
                continue;
            }

            final boolean isSelected = selectedLangs.contains(code);
            final boolean isCurrentMain = code.equals(currentAppLanguage);

            LinearLayout itemRow = new LinearLayout(this);
            itemRow.setOrientation(LinearLayout.HORIZONTAL);
            itemRow.setGravity(Gravity.CENTER_VERTICAL);
            itemRow.setPadding(14, 16, 14, 16);

            GradientDrawable itemBg = new GradientDrawable();
            itemBg.setCornerRadius(14);
            itemBg.setColor(isSelected ? (isSystemDark ? Color.parseColor("#260809") : Color.parseColor("#FFE8E9")) : (isSystemDark ? Color.parseColor("#141416") : Color.parseColor("#FFFFFF")));
            itemBg.setStroke(1, isSelected ? themeAccent : themeBorder);
            itemRow.setBackground(itemBg);

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, 10);
            itemRow.setLayoutParams(rowParams);

            TextView tvFlag = new TextView(this);
            tvFlag.setText(flag);
            tvFlag.setTextSize(22);
            tvFlag.setPadding(0, 0, 16, 0);
            itemRow.addView(tvFlag);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView tvName = new TextView(this);
            tvName.setText(name + (isCurrentMain ? " (Main ★)" : (isSelected ? " ✓" : "")));
            tvName.setTextSize(14);
            tvName.setTextColor(isSelected ? themeAccent : themeText);
            textCol.addView(tvName);

            TextView tvScript = new TextView(this);
            tvScript.setText("Script: " + script + "  [" + code.toUpperCase() + "]");
            tvScript.setTextSize(10);
            tvScript.setTextColor(themeSubtext);
            textCol.addView(tvScript);

            itemRow.addView(textCol);

            if (isSelected) {
                Button btnMakeMain = new Button(this);
                btnMakeMain.setText(isCurrentMain ? "★ Main" : "Set Main");
                btnMakeMain.setTextSize(10);
                btnMakeMain.setTypeface(Typeface.MONOSPACE);
                btnMakeMain.setTextColor(Color.WHITE);
                btnMakeMain.setFocusable(false);
                btnMakeMain.setFocusableInTouchMode(false);

                GradientDrawable mainBtnBg = new GradientDrawable();
                mainBtnBg.setCornerRadius(10);
                mainBtnBg.setColor(isCurrentMain ? Color.parseColor("#00E676") : themeAccent);
                btnMakeMain.setBackground(mainBtnBg);

                LinearLayout.LayoutParams lpMain = new LinearLayout.LayoutParams(180, 75);
                lpMain.setMargins(8, 0, 8, 0);
                btnMakeMain.setLayoutParams(lpMain);

                btnMakeMain.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        currentAppLanguage = code;
                        selectedLangs.remove(code);
                        selectedLangs.add(0, code);

                        prefs.edit()
                            .putString("active_languages", TextUtils.join(",", selectedLangs))
                        .putString("current_language", currentAppLanguage)
                        .commit();

                        renderLanguageItems(container, prefs, filter);
                        Toast.makeText(MainActivity.this, name + " is now Main Language", Toast.LENGTH_SHORT).show();
        refreshLanguageUi();
                    }
                });
                itemRow.addView(btnMakeMain);
            }

            itemRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelected) {
                        if (selectedLangs.size() > 1) {
                            selectedLangs.remove(code);
                            if (code.equals(currentAppLanguage)) {
                                currentAppLanguage = selectedLangs.get(0);
                                prefs.edit().putString("current_language", currentAppLanguage).apply();
                            }
                        } else {
                            Toast.makeText(MainActivity.this, "At least 1 language must remain selected.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    } else {
                        if (selectedLangs.size() >= 3) {
                            selectedLangs.remove(selectedLangs.size() - 1);
                        }
                        selectedLangs.add(code);
                    }

                    prefs.edit().putString("active_languages", TextUtils.join(",", selectedLangs)).apply();
                    renderLanguageItems(container, prefs, filter);
                }
            });

            container.addView(itemRow);
        }
    }

    private LinearLayout createCardView() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(26, 26, 26, 26);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(themeSurface);
        bg.setCornerRadius(20);
        bg.setStroke(1, themeBorder);
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 24);
        card.setLayoutParams(lp);
        return card;
    }

    private void addCardTitle(LinearLayout card, String titleText) {
        TextView tv = new TextView(this);
        bindLocalizedText(tv, titleText);
        tv.setTextColor(themeAccent);
        tv.setTextSize(16);
        tv.setTag(0x7f0b0003, Boolean.TRUE);
        tv.setTypeface(loadDotoTypeface(900, 0));
        tv.setPadding(4, 0, 4, 4);
        card.addView(tv);
    }

    private void addCardSubTitle(LinearLayout card, String subText) {
        TextView tv = new TextView(this);
        bindLocalizedText(tv, subText);
        tv.setTextColor(themeSubtext);
        tv.setTextSize(11);
        if (dotMatrixFont != null) tv.setTypeface(dotMatrixFont); else tv.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 14, 0, 4);
        tv.setLayoutParams(lp);
        card.addView(tv);
    }

    private Button createActionButton(String text, boolean isPrimary) {
        Button btn = new Button(this);
        btn.setText(tr(text));
        btn.setTag(0x7f0b0001, text);
        btn.setTypeface(dotMatrixFont != null ? dotMatrixFont : Typeface.MONOSPACE);
        btn.setTextSize(13);
        btn.setAllCaps(false);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(14);
        shape.setColor(isPrimary ? themeAccent : (isSystemDark ? Color.parseColor("#1C1C1E") : Color.parseColor("#EAEAEF")));
        btn.setTextColor(isPrimary ? Color.WHITE : themeText);
        btn.setBackground(shape);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 124);
        p.setMargins(0, 4, 0, 8);
        btn.setLayoutParams(p);
        return btn;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            if (requestCode == REQ_PICK_IMAGE) {
                try {
                    Uri imageUri = data.getData();
                    InputStream is = getContentResolver().openInputStream(imageUri);
                    Bitmap originalBmp = BitmapFactory.decodeStream(is);
                    if (is != null) is.close();

                    if (originalBmp != null) {
                        showManualCropDialog(originalBmp);
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Failed to load image: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        }
    }
}
