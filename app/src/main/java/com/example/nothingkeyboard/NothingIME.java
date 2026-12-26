package com.example.nothingkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class NothingIME extends InputMethodService {

    private static class TrieNode {
        final Map<Character, TrieNode> children = new HashMap<>();
        final List<String> words = new ArrayList<>();
    }

    private final TrieNode trieRoot = new TrieNode();
    private final Object dictLock = new Object();
    private final ExecutorService suggestionExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger suggestionSeq = new AtomicInteger(0);

    private FrameLayout rootFrame;
    private ImageView bgImageView;
    private LinearLayout rootLayout;
    private LinearLayout keyboardLayout;
    private LinearLayout quickToolbarRow;
    private LinearLayout resizeControlRow;
    private boolean isQuickMenuOpen = false;
    private String lastTrackedInProgressWord = "";
    private String lastBgPhotoKey = "";
    private boolean showBarIcons = true;
    private org.json.JSONObject imeUiMap = null;
    private org.json.JSONObject imeUiFallback = null;
    private void loadImeUiStrings() {
        try {
            String lang = prefs.getString("current_language", "en");
            java.io.InputStream is = getAssets().open("ui_strings.json");
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder(); String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            org.json.JSONObject all = new org.json.JSONObject(sb.toString());
            imeUiFallback = all.optJSONObject("en");
            String _lk = (lang != null) ? lang.trim().toLowerCase(java.util.Locale.US) : "en";
            imeUiMap = all.optJSONObject(_lk);
            if (imeUiMap == null && _lk.contains("_")) imeUiMap = all.optJSONObject(_lk.split("_")[0]);
            if (imeUiMap == null && _lk.contains("-")) imeUiMap = all.optJSONObject(_lk.split("-")[0]);
            if (imeUiMap == null) imeUiMap = imeUiFallback;
        } catch (Exception e) {}
    }
    private String trIme(String key, String fallback) {
        if (imeUiMap != null && imeUiMap.has(key)) return imeUiMap.optString(key, fallback);
        if (imeUiFallback != null && imeUiFallback.has(key)) return imeUiFallback.optString(key, fallback);
        return fallback;
    }
    private boolean isResizeMode = false;
    private static final int MIN_KEY_HEIGHT = 95;
    private static final int MAX_KEY_HEIGHT = 210;
    private LinearLayout suggestionRow;
    private ScrollView emojiScrollView;
    private Vibrator vibrator;
    private AudioManager audioManager;
    private SharedPreferences prefs;
    private Typeface activeFont;
    private PopupWindow previewPopup;
    private TextView popupText;
    private PopupWindow quickEmojiPopup;
    private PopupWindow langPopup;

    private Runnable activeRolloverCommit = null;
    private View activePressedKeyView = null;
    private int touchSlopPx = 24;

    private final Handler popupWatchdogHandler = new Handler(Looper.getMainLooper());
    private final Runnable popupWatchdogRunnable = new Runnable() {
        @Override
        public void run() {
            dismissPopupPreview();
        }
    };

    private final Handler langPopupHandler = new Handler(Looper.getMainLooper());
    private final Runnable langPopupDismissRunnable = new Runnable() {
        @Override
        public void run() {
            dismissLangPopup();
        }
    };

    private boolean isCaps = false;
    private boolean isCapsLock = false;
    private boolean manualCapsOverride = false;
    private boolean isSymbols = false;
    private boolean isSymbolsAlt = false;
    private boolean isJaPage2 = false;
    private boolean isEmoji = false;

    private boolean showNumberRow = true;
    private boolean showCommaButton = true;
    private boolean showEmojiButton = true;
    private boolean sendStyledFont = false;
    private boolean showKeyPopup = true;
    private boolean autoCapsEnabled = true;
    private boolean soundEnabled = false;
    private float soundVolume = 0.6f;
    private int vibeDuration = 35;
    private boolean showKeyBorders = true;
    private int keyStrokeWidth = 1;

    private int keyFontSize = 17;
    private int hintFontSize = 10;
    private int emojiFontSize = 24;
    private int keySpacingH = 4;
    private int keySpacingV = 4;
    private float keyDensityAlpha = 1.0f;
    private int keyHeight = 140;
    private int longPressDelay = 350;
    private String keyShape = "round";
    private String fontStyle = "dot";
    private String oneHandedMode = "off";
    private boolean smartTypoFix = true;
    private String activeDisplayEmoji = "☺";
    private boolean dynamicRecentEmoji = true;

    private final Set<String> userLearnedWords = new LinkedHashSet<>();
    private final Map<String, Integer> pendingWordCounts = new HashMap<>();
    private final Map<String, Integer> userWordFrequency = new HashMap<>();
    private final Map<String, List<String>> userLearnedBigrams = new HashMap<>();
    private final Map<String, List<String>> userLearnedTrigrams = new HashMap<>();
    private String lastAutoLearnedWord = "";

    private final List<String> activeLanguageSlots = new ArrayList<>();
    private int currentLanguageIndex = 0;
    private String currentLanguage = "en";
    private boolean isPcMode = false;
    private boolean isCtrlActive = false;
    private boolean isAltActive = false;
    private boolean isModeHoldCtrl = false;
    private boolean modeHoldUsedForShortcut = false;
    private LinearLayout pcModeRow;

    private final List<String> recentEmojis = new ArrayList<>();
    private String activeSearchTag = "All";
    private String lastIndicConsonant = "";
    private boolean hasPressedIndicConsonant = false;
    private String previousFinishedWord = "";
    private String prevPrevFinishedWord = "";

    private int colBg, colKeyNormal, colKeyText, colActionKey, colActionText, colStroke, colHintText, colDeleteKey, colDeleteText, colShiftKey, colShiftText;
    private boolean isCustomBackground = false;

    private final String[] INDIC_VOWELS = {"अ", "आ", "इ", "ई", "उ", "ऊ", "ए", "ऐ", "ओ", "औ", "अं", "अः", "ॲ", "ऑ"};
    private final String[] INDIC_MATRAS = {"", "ा", "ि", "ी", "ु", "ू", "े", "ै", "ो", "ौ", "ं", "ः", "ॅ", "ॉ", "्"};

    private static final Map<Character, float[]> KEY_COORDS = new HashMap<>();
    static {
        String[] qwerty = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        float[] rowOffsets = {0.0f, 0.3f, 0.8f};
        for (int r = 0; r < qwerty.length; r++) {
            for (int c = 0; c < qwerty[r].length(); c++) {
                KEY_COORDS.put(qwerty[r].charAt(c), new float[]{r, c + rowOffsets[r]});
            }
        }
    }

    private static final Map<String, String[]> BASE_BIGRAMS = new HashMap<>();
    private static final Map<String, String[]> BASE_TRIGRAMS = new HashMap<>();
    static {
        BASE_BIGRAMS.put("thank", new String[]{"you", "god", "everyone"});
        BASE_BIGRAMS.put("thanks", new String[]{"a", "for", "bro"});
        BASE_BIGRAMS.put("good", new String[]{"morning", "night", "luck"});
        BASE_BIGRAMS.put("how", new String[]{"are", "is", "much"});
        BASE_BIGRAMS.put("see", new String[]{"you", "the", "that"});
        BASE_BIGRAMS.put("i", new String[]{"am", "will", "have"});
        BASE_BIGRAMS.put("you", new String[]{"are", "can", "have"});
        BASE_BIGRAMS.put("we", new String[]{"are", "can", "will"});
        BASE_BIGRAMS.put("please", new String[]{"send", "check", "let"});
        BASE_BIGRAMS.put("let", new String[]{"me", "us", "know"});
        BASE_BIGRAMS.put("on", new String[]{"the", "my", "time"});
        BASE_BIGRAMS.put("in", new String[]{"the", "my", "this"});
        BASE_BIGRAMS.put("at", new String[]{"the", "home", "work"});
        BASE_BIGRAMS.put("call", new String[]{"me", "you", "back"});
        BASE_BIGRAMS.put("happy", new String[]{"birthday", "new", "to"});

        BASE_TRIGRAMS.put("how are", new String[]{"you", "things", "we"});
        BASE_TRIGRAMS.put("thank you", new String[]{"so", "very", "for"});
        BASE_TRIGRAMS.put("see you", new String[]{"soon", "later", "tomorrow"});
        BASE_TRIGRAMS.put("let me", new String[]{"know", "check", "see"});
        BASE_TRIGRAMS.put("i am", new String[]{"going", "here", "fine"});
        BASE_TRIGRAMS.put("i will", new String[]{"be", "call", "send"});
        BASE_TRIGRAMS.put("on my", new String[]{"way", "phone", "side"});
        BASE_TRIGRAMS.put("what is", new String[]{"the", "your", "this"});
        BASE_TRIGRAMS.put("where are", new String[]{"you", "we", "they"});
        BASE_TRIGRAMS.put("happy birthday", new String[]{"to", "bro", "my"});
    }

    private static final Map<String, String[]> SMART_EMOJI_MAP = new HashMap<>();
    static {
        SMART_EMOJI_MAP.put("love", new String[]{"❤️", "😍"});
        SMART_EMOJI_MAP.put("heart", new String[]{"❤️", "💖"});
        SMART_EMOJI_MAP.put("happy", new String[]{"😊", "😁"});
        SMART_EMOJI_MAP.put("fire", new String[]{"🔥", "⚡"});
        SMART_EMOJI_MAP.put("cool", new String[]{"😎", "🤙"});
        SMART_EMOJI_MAP.put("party", new String[]{"🥳", "🎉"});
        SMART_EMOJI_MAP.put("dog", new String[]{"🐶", "🐕"});
        SMART_EMOJI_MAP.put("cat", new String[]{"🐱", "🐈"});
        SMART_EMOJI_MAP.put("car", new String[]{"🚗", "🚘"});
        SMART_EMOJI_MAP.put("tea", new String[]{"☕", "🍵"});
        SMART_EMOJI_MAP.put("good", new String[]{"👍", "✨"});
        SMART_EMOJI_MAP.put("hi", new String[]{"👋", "😊"});
        SMART_EMOJI_MAP.put("hello", new String[]{"👋", "😃"});
        SMART_EMOJI_MAP.put("प्रेम", new String[]{"❤️", "😍"});
        SMART_EMOJI_MAP.put("प्यार", new String[]{"❤️", "😍"});
        SMART_EMOJI_MAP.put("माया", new String[]{"❤️", "🥰"});
        SMART_EMOJI_MAP.put("हृदय", new String[]{"❤️", "💖"});
        SMART_EMOJI_MAP.put("दिल", new String[]{"❤️", "💖"});
        SMART_EMOJI_MAP.put("आनंद", new String[]{"😊", "😁"});
        SMART_EMOJI_MAP.put("खुश", new String[]{"😊", "😄"});
        SMART_EMOJI_MAP.put("खुशी", new String[]{"😊", "🥳"});
        SMART_EMOJI_MAP.put("हसणे", new String[]{"😂", "😄"});
        SMART_EMOJI_MAP.put("दुःख", new String[]{"😢", "😔"});
        SMART_EMOJI_MAP.put("राग", new String[]{"😡", "😤"});
        SMART_EMOJI_MAP.put("आग", new String[]{"🔥", "⚡"});
        SMART_EMOJI_MAP.put("पार्टी", new String[]{"🥳", "🎉"});
        SMART_EMOJI_MAP.put("वाढदिवस", new String[]{"🎂", "🥳"});
        SMART_EMOJI_MAP.put("जन्मदिन", new String[]{"🎂", "🎉"});
        SMART_EMOJI_MAP.put("कुत्रा", new String[]{"🐶", "🐕"});
        SMART_EMOJI_MAP.put("कुत्ता", new String[]{"🐶", "🐕"});
        SMART_EMOJI_MAP.put("मांजर", new String[]{"🐱", "🐈"});
        SMART_EMOJI_MAP.put("बिल्ली", new String[]{"🐱", "🐈"});
        SMART_EMOJI_MAP.put("गाडी", new String[]{"🚗", "🚘"});
        SMART_EMOJI_MAP.put("चहा", new String[]{"☕", "🍵"});
        SMART_EMOJI_MAP.put("चाय", new String[]{"☕", "🍵"});
        SMART_EMOJI_MAP.put("पाणी", new String[]{"💧", "🌊"});
        SMART_EMOJI_MAP.put("पानी", new String[]{"💧", "🌊"});
        SMART_EMOJI_MAP.put("जेवण", new String[]{"🍽️", "🍛"});
        SMART_EMOJI_MAP.put("खाना", new String[]{"🍽️", "🍛"});
        SMART_EMOJI_MAP.put("छान", new String[]{"👍", "✨"});
        SMART_EMOJI_MAP.put("मस्त", new String[]{"🔥", "😎"});
        SMART_EMOJI_MAP.put("अच्छा", new String[]{"👍", "😊"});
        SMART_EMOJI_MAP.put("नमस्कार", new String[]{"🙏", "😊"});
        SMART_EMOJI_MAP.put("नमस्ते", new String[]{"🙏", "😊"});
        SMART_EMOJI_MAP.put("धन्यवाद", new String[]{"🙏", "✨"});
        SMART_EMOJI_MAP.put("आभार", new String[]{"🙏", "❤️"});
        SMART_EMOJI_MAP.put("मित्र", new String[]{"🤝", "😊"});
        SMART_EMOJI_MAP.put("दोस्त", new String[]{"🤝", "😎"});
        SMART_EMOJI_MAP.put("भारत", new String[]{"🇮🇳", "✨"});
        SMART_EMOJI_MAP.put("prem", new String[]{"❤️", "😍"});
        SMART_EMOJI_MAP.put("pyar", new String[]{"❤️", "😍"});
        SMART_EMOJI_MAP.put("anand", new String[]{"😊", "😁"});
        SMART_EMOJI_MAP.put("khush", new String[]{"😊", "😄"});
        SMART_EMOJI_MAP.put("chaha", new String[]{"☕", "🍵"});
        SMART_EMOJI_MAP.put("chai", new String[]{"☕", "🍵"});
        SMART_EMOJI_MAP.put("chhan", new String[]{"👍", "✨"});
        SMART_EMOJI_MAP.put("mast", new String[]{"🔥", "😎"});
        SMART_EMOJI_MAP.put("accha", new String[]{"👍", "😊"});
        SMART_EMOJI_MAP.put("namaskar", new String[]{"🙏", "😊"});
        SMART_EMOJI_MAP.put("namaste", new String[]{"🙏", "😊"});
        SMART_EMOJI_MAP.put("dhanyavad", new String[]{"🙏", "✨"});
        SMART_EMOJI_MAP.put("dost", new String[]{"🤝", "😎"});
        SMART_EMOJI_MAP.put("mitra", new String[]{"🤝", "😊"});
        SMART_EMOJI_MAP.put("bharat", new String[]{"🇮🇳", "✨"});
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener livePrefListener =
        new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override
            public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if ("saved_recent_emojis".equals(key) || "user_learned_words_list".equals(key) || "user_word_freq_map".equals(key) || "ime_active_language".equals(key) || (key != null && (key.startsWith("lang_recent_") || key.startsWith("lang_bi_")))) return;
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        dismissPopupPreview();
                        reloadConfig();
                        applyBackgroundPhoto();
                        if (rootLayout != null) rootLayout.setBackgroundColor(isCustomBackground ? Color.TRANSPARENT : colBg);
                        if (suggestionRow != null) {
                            suggestionRow.setBackgroundColor(isCustomBackground ? Color.TRANSPARENT : colBg);
                            applyErgonomicSuggestionBarStyle();
                        }
                        if (keyboardLayout != null) {
                            renderKeyboard();
                            updateSuggestions();
                        }
                    }
                });
            }
        };

    private final Handler deleteLoopHandler = new Handler(Looper.getMainLooper());
    private boolean isHoldingBackspace = false;
    private long backspaceStartTime = 0;

    private final Runnable deleteLoopRunnable = new Runnable() {
        @Override
        public void run() {
            if (isHoldingBackspace) {
                long duration = System.currentTimeMillis() - backspaceStartTime;
                if (duration > 800) {
                    deleteWholeWordAtOnce();
                    playKeyFeedback(AudioManager.FX_KEYPRESS_DELETE, null);
                    deleteLoopHandler.postDelayed(this, 160);
                } else {
                    deleteSingleChar();
                    playKeyFeedback(AudioManager.FX_KEYPRESS_DELETE, null);
                    deleteLoopHandler.postDelayed(this, 60);
                }
            }
        }
    };

    private final String[] NUMBER_ROW = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private final String[] EN_R1 = {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"};
    private final String[] EN_R2 = {"A", "S", "D", "F", "G", "H", "J", "K", "L"};
    private final String[] EN_R3 = {"Z", "X", "C", "V", "B", "N", "M"};

    private final String[] DEVA_R1 = {"क", "ख", "ग", "घ", "च", "छ", "ज", "झ", "ट", "ठ"};
    private final String[] DEVA_R2 = {"त", "थ", "द", "ध", "न", "प", "फ", "ब", "भ", "म"};
    private final String[] DEVA_R3 = {"य", "र", "ल", "व", "श", "ष", "स", "ह"};

    private final String[] ARABIC_R1 = {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"};
    private final String[] ARABIC_R2 = {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"};
    private final String[] ARABIC_R3 = {"ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"};

    private final String[] CYRILLIC_R1 = {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Щ", "З", "Х"};
    private final String[] CYRILLIC_R2 = {"Ф", "Ы", "В", "А", "П", "Р", "О", "Л", "Д", "Ж", "Э"};
    private final String[] CYRILLIC_R3 = {"Я", "Ч", "С", "М", "И", "Т", "Ь", "Б", "Ю"};

    private final String[] TAMIL_R1 = {"அ", "ஆ", "இ", "ஈ", "உ", "ஊ", "எ", "ஏ", "ஐ", "ஒ"};
    private final String[] TAMIL_R2 = {"க", "ங", "ச", "ஞ", "ட", "ண", "த", "ந", "ப", "ம"};
    private final String[] TAMIL_R3 = {"ய", "ர", "ல", "வ", "ழ", "ள", "ற", "ன"};

    private final String[] TELUGU_R1 = {"క", "ఖ", "గ", "ఘ", "చ", "ఛ", "జ", "ఝ", "ట", "ఠ"};
    private final String[] TELUGU_R2 = {"త", "థ", "ద", "ధ", "న", "ప", "ఫ", "బ", "భ", "మ"};
    private final String[] TELUGU_R3 = {"య", "ర", "ల", "వ", "శ", "ష", "స", "హ"};

    private final String[] BENGALI_R1 = {"ক", "খ", "গ", "ঘ", "ঙ", "চ", "ছ", "জ", "ঝ", "ঞ"};
    private final String[] BENGALI_R2 = {"ট", "ঠ", "ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন"};
    private final String[] BENGALI_R3 = {"প", "ফ", "ব", "ভ", "ম", "য", "র", "ল", "স", "হ"};

    private final String[] HINTS_R1_SYMS = {"@", "#", "$", "_", "&", "-", "+", "(", ")", "/"};
    private final String[] HINTS_R1_NUMS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private final String[] HINTS_R2 = {"*", "\"", "'", ":", ";", "!", "?", "%", "~"};
    private final String[] HINTS_R3 = {"<", ">", "=", "{", "}", "[", "]"};

    private final String[] SYM_ROW_1 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private final String[] SYM_ROW_2 = {"@", "#", "$", "%", "&", "-", "+", "(", ")"};
    private final String[] SYM_ROW_3 = {"*", "\"", "'", ":", ";", "!", "?"};

    private final String[] SYM_ALT_1 = {"~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"};
    private final String[] SYM_ALT_2 = {"£", "¢", "€", "¥", "^", "°", "=", "{", "}"};
    private final String[] SYM_ALT_3 = {"\\", "%", "©", "®", "™", "[", "]"};

    private final String[] EMOJI_SMILEYS = {
        "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "🥲", "🥹", "😊", "😇", "🙂", "🙃", "😉", "😌",
        "😍", "🥰", "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🥸",
        "🤩", "🥳", "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️", "😣", "😖", "😫", "😩", "🥺", "😢",
        "😭", "😤", "😠", "😡", "🤬", "🤯", "😳", "🥵", "🥶", "😱", "😨", "😰", "😥", "😓", "🫣", "🤗",
        "🫡", "🤔", "🫢", "🤭", "🤫", "🤥", "😶", "😐", "😑", "😬", "🫠", "🙄", "😯", "😦", "😧", "😮",
        "😲", "🥱", "😴", "🤤", "😪", "😵", "🤐", "🥴", "🤢", "🤮", "🤧", "😷", "🤒", "🤕", "🤑", "🤠",
        "😈", "👿", "👹", "👺", "🤡", "💩", "👻", "💀", "☠️", "👽", "👾", "🤖", "🎃", "😺", "😸", "😹"
    };
    private final String[] EMOJI_GESTURES = {
        "👍", "👎", "👊", "✊", "🤛", "🤜", "👏", "🙌", "👐", "🤲", "🤝", "🙏", "✍️", "💪", "👌", "🤌",
        "🤏", "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👋", "🤚", "🖐️", "✋", "🖖", "🫱", "🫲", "🫳", "🫴",
        "👈", "👉", "👆", "🖕", "👇", "☝️", "🫵", "💅", "🤳", "🦾", "🦿", "🦵", "🦶", "👂", "👃", "🧠"
    };
    private final String[] EMOJI_HEARTS = {
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❤️‍🔥", "❤️‍🩹", "❣️", "💕", "💞", "💓",
        "💗", "💖", "💘", "💝", "💟", "☮️", "✝️", "☪️", "🕉️", "☸️", "✡️", "🔯", "🕎", "☯️", "☦️", "🛐",
        "⛎", "♈", "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐", "♑", "♒", "♓", "🆔", "⚛️", "♾️"
    };
    private final String[] EMOJI_ANIMALS = {
        "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔",
        "🐧", "🐦", "🐤", "🦆", "🦅", "🦉", "🦇", "🐺", "🐗", "🐴", "🦄", "🐝", "🪱", "🐛", "🦋", "🐌",
        "🐞", "🐜", "🪰", "🪲", "🪳", "🦟", "🦗", "🕷️", "🦂", "🐢", "🐍", "🦎", "🦖", "🦕", "🐙", "🦑",
        "🦐", "🦞", "🦀", "🐡", "🐠", "🐟", "🐬", "🐳", "🐋", "🦈", "🐊", "🐅", "🐆", "🦓", "🦍", "🦧"
    };
    private final String[] EMOJI_FOOD = {
        "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🫐", "🍒", "🍑", "🥭", "🍍", "🥥", "🥝",
        "🍅", "🥑", "🥦", "🥬", "🥒", "🌶️", "🫑", "🌽", "🥕", "🫒", "🧄", "🧅", "🥔", "🍠", "🥐", "🥯",
        "🍞", "🥖", "🥨", "🧀", "🥚", "🍳", "🧈", "🥞", "🧇", "🥓", "🥩", "🍗", "🍖", "🌭", "🍔", "🍟",
        "🍕", "🫓", "🥪", "🥙", "🧆", "🌮", "🌯", "🫔", "🥗", "🥘", "🫕", "🥫", "🍝", "🍜", "🍲", "🍛",
        "🍣", "🍱", "🥟", "🦪", "🍤", "🍙", "🍚", "🍘", "🍥", "🥠", "🥮", "🍢", "🍡", "🍧", "🍨", "🍦",
        "🥧", "🧁", "🍰", "🎂", "🍮", "🍭", "🍬", "🍫", "🍿", "🍩", "🍪", "🌰", "🥜", "🍯", "🥛", "☕"
    };
    private final String[] EMOJI_OBJECTS = {
        "☕", "🍵", "🧃", "🥤", "🧋", "🍶", "🍺", "🍻", "🥂", "🍷", "🥃", "🍸", "🍹", "🧉", "🍾", "🧊",
        "🏆", "🥇", "🥈", "🥉", "🏅", "🎖️", "🏵️", "🎗️", "🎫", "🎟️", "🎪", "🎭", "🎨", "🎬", "🎤", "🎧",
        "🎼", "🎹", "🥁", "🪘", "🎷", "🎺", "🪗", "🎸", "🪕", "🎻", "🎲", "♟️", "🎯", "🎳", "🎮", "🎰",
        "📱", "📲", "💻", "⌨️", "🖥️", "🖨️", "🖱️", "🖲️", "🕹️", "🗜️", "💽", "💾", "💿", "📀", "📼", "📷",
        "📸", "📹", "🎥", "📽️", "🎞️", "📞", "☎️", "📟", "📠", "📺", "📻", "🎙️", "🎚️", "🎛️", "🧭", "⏱️",
        "⏲️", "⏰", "🕰️", "⌛", "⏳", "📡", "🔋", "🪫", "🔌", "💡", "🔦", "🕯️", "🪔", "🧯", "🛢️", "💸",
        "💵", "💴", "💶", "💷", "🪙", "💰", "💳", "💎", "⚖️", "🪜", "🧰", "🪛", "🔧", "🔨", "⚒️", "🛠️",
        "⛏️", "🪚", "🔩", "⚙️", "🪤", "🧱", "⛓️", "🧲", "🔫", "💣", "🧨", "🪓", "🔪", "🗡️", "⚔️", "🛡️",
        "🚀", "🛸", "🚁", "🛶", "⛵", "🚤", "🛥️", "🛳️", "⛴️", "🚢", "🚗", "🚕", "🚙", "🚌", "🚎", "🏎️",
        "🚓", "🚑", "🚒", "🚐", "🛻", "🚚", "🚛", "🚜", "🦯", "🦽", "🦼", "🛴", "🚲", "🛵", "🏍️", "🛺",
        "⚡", "🔥", "💥", "✨", "🌟", "💫", "⭐", "🌈", "☀️", "🌤️", "⛅", "🌥️", "☁️", "🌦️", "🌧️", "⛈️",
        "🌩️", "🌨️", "❄️", "☃️", "⛄", "🌬️", "💨", "💧", "💦", "🌊", "🎉", "🎊", "🎈", "🎁", "🎀", "🇮🇳"
    };

    private final String[] EN_BIG_DICTIONARY = {
        "able", "about", "above", "accept", "access", "account", "achieve", "across", "act", "action",
        "active", "activity", "actual", "actually", "add", "address", "admin", "admit", "adult", "advance",
        "advantage", "advice", "affect", "afford", "afraid", "after", "afternoon", "again", "against", "age",
        "agency", "agent", "agree", "ahead", "air", "airport", "alarm", "album", "alert", "alive",
        "all", "allow", "almost", "alone", "along", "already", "also", "although", "always", "amazing",
        "amount", "analysis", "and", "anger", "angle", "angry", "animal", "announce", "annual", "another",
        "answer", "any", "anybody", "anymore", "anyone", "anything", "anyway", "anywhere", "apart", "apartment",
        "apologize", "app", "appear", "apple", "apply", "appoint", "approach", "appropriate", "approve", "area",
        "argue", "arm", "army", "around", "arrange", "arrest", "arrive", "art", "article", "artist",
        "ask", "asleep", "aspect", "assist", "assume", "at", "attack", "attempt", "attend", "attention",
        "attitude", "attract", "audience", "author", "auto", "available", "average", "avoid", "awake", "award",
        "aware", "away", "awesome", "awful", "baby", "back", "background", "bad", "badly", "bag",
        "balance", "ball", "band", "bank", "bar", "base", "basic", "basically", "basis", "basket",
        "bath", "battery", "battle", "beach", "bear", "beat", "beautiful", "beauty", "because", "become",
        "bed", "bedroom", "before", "begin", "beginning", "behavior", "behind", "being", "believe", "bell",
        "belong", "below", "belt", "bench", "bend", "beneath", "benefit", "beside", "best", "bet",
        "better", "between", "beyond", "bicycle", "big", "bike", "bill", "billion", "bird", "birth",
        "birthday", "bit", "bite", "black", "blame", "blank", "blind", "block", "blood", "blow",
        "blue", "board", "boat", "body", "bone", "book", "border", "born", "borrow", "boss",
        "both", "bother", "bottle", "bottom", "bowl", "box", "boy", "brain", "branch", "brand",
        "brave", "bread", "break", "breakfast", "breath", "breathe", "bridge", "brief", "bright", "brilliant",
        "bring", "broad", "brother", "brown", "brush", "budget", "build", "building", "burn", "bus",
        "business", "busy", "but", "butter", "button", "buy", "buyer", "bye", "cable", "cake",
        "calculate", "call", "calm", "camera", "camp", "campaign", "can", "cancel", "cancer", "candidate",
        "cap", "capable", "capacity", "capital", "captain", "car", "card", "care", "career", "careful",
        "carefully", "carry", "case", "cash", "cast", "cat", "catch", "category", "cause", "celebrate",
        "cell", "center", "central", "century", "certain", "certainly", "chain", "chair", "challenge", "champion",
        "chance", "change", "channel", "chapter", "character", "charge", "chart", "chase", "cheap", "check",
        "cheese", "chemical", "chest", "chicken", "chief", "child", "childhood", "children", "choice", "choose",
        "church", "circle", "citizen", "city", "civil", "claim", "class", "classic", "clean", "clear",
        "clearly", "client", "climate", "climb", "clock", "close", "closely", "clothes", "cloud", "club",
        "coach", "coal", "coast", "coat", "code", "coffee", "cold", "collect", "collection", "college",
        "color", "column", "combine", "come", "comfort", "comfortable", "command", "comment", "commercial", "commit",
        "common", "communicate", "community", "company", "compare", "compete", "competition", "complain", "complete", "completely",
        "complex", "computer", "concentrate", "concept", "concern", "condition", "conference", "confidence", "confirm", "conflict",
        "connect", "connection", "consider", "consist", "constant", "construct", "contact", "contain", "content", "contest",
        "context", "continue", "contract", "control", "conversation", "cook", "cool", "copy", "corner", "correct",
        "cost", "could", "count", "country", "couple", "courage", "course", "court", "cover", "create",
        "creative", "credit", "crew", "crime", "crisis", "critical", "cross", "crowd", "cry", "culture",
        "cup", "current", "currently", "customer", "cut", "cycle", "dad", "daily", "damage", "dance",
        "danger", "dangerous", "dark", "data", "date", "daughter", "day", "dead", "deal", "dear",
        "death", "debate", "debt", "decade", "decide", "decision", "deep", "deeply", "defeat", "defend",
        "define", "definitely", "degree", "delay", "deliver", "delivery", "demand", "department", "depend", "describe",
        "description", "design", "designer", "desire", "desk", "detail", "detect", "determine", "develop", "development",
        "device", "diamond", "dictionary", "die", "difference", "different", "difficult", "difficulty", "digital", "dinner",
        "direct", "direction", "directly", "director", "dirty", "discover", "discuss", "discussion", "disease", "dish",
        "display", "distance", "distribute", "district", "divide", "doctor", "document", "dog", "dollar", "done",
        "door", "double", "doubt", "down", "download", "draft", "drag", "drama", "draw", "dream",
        "dress", "drink", "drive", "driver", "drop", "drug", "dry", "due", "during", "dust",
        "duty", "each", "early", "earn", "earth", "easily", "east", "easy", "eat", "economic",
        "economy", "edge", "edit", "education", "effect", "effective", "effort", "egg", "eight", "either",
        "electric", "element", "else", "email", "emergency", "emotion", "employee", "empty", "enable", "end",
        "energy", "engine", "engineer", "enjoy", "enough", "ensure", "enter", "entire", "environment", "equal",
        "equipment", "error", "escape", "especially", "essential", "establish", "even", "evening", "event", "eventually",
        "ever", "every", "everybody", "everyday", "everyone", "everything", "everywhere", "evidence", "exact", "exactly",
        "exam", "example", "excellent", "except", "exchange", "excited", "exciting", "exercise", "exist", "exit",
        "expect", "experience", "expert", "explain", "explore", "express", "extra", "eye", "face", "fact",
        "factor", "factory", "fail", "fair", "fall", "false", "familiar", "family", "famous", "fan",
        "far", "farm", "fast", "father", "favorite", "fear", "feature", "feed", "feel", "feeling",
        "female", "few", "field", "fight", "figure", "file", "fill", "film", "final", "finally",
        "finance", "financial", "find", "fine", "finger", "finish", "fire", "firm", "first", "fish",
        "fit", "five", "fix", "flag", "flat", "flight", "floor", "flow", "flower", "fly",
        "focus", "follow", "food", "foot", "football", "for", "force", "foreign", "forest", "forever",
        "forget", "form", "formal", "forward", "found", "four", "free", "freedom", "fresh", "friend",
        "friendly", "from", "front", "fruit", "fuel", "full", "fully", "fun", "function", "fund",
        "funny", "furniture", "future", "gain", "game", "garden", "gas", "gate", "gather", "general",
        "generally", "generate", "generation", "gentle", "get", "gift", "girl", "give", "glad", "glass",
        "global", "go", "goal", "gold", "golden", "good", "goodbye", "government", "grab", "grade",
        "grand", "great", "green", "ground", "group", "grow", "growth", "guard", "guess", "guest",
        "guide", "guitar", "gun", "guy", "habit", "hair", "half", "hall", "hand", "handle",
        "hang", "happen", "happy", "hard", "hardly", "hat", "have", "head", "health", "healthy",
        "hear", "heart", "heat", "heavy", "hello", "help", "helpful", "here", "hero", "hide",
        "high", "highly", "hill", "history", "hit", "hold", "hole", "holiday", "home", "honest",
        "hope", "horse", "hospital", "hot", "hotel", "hour", "house", "how", "however", "huge",
        "human", "hundred", "hungry", "hurry", "hurt", "husband", "ice", "idea", "identify", "ignore",
        "image", "imagine", "immediately", "impact", "important", "improve", "include", "income", "increase", "indeed",
        "independent", "india", "indian", "indicate", "individual", "industry", "information", "inside", "instead", "interest",
        "interesting", "international", "internet", "interview", "into", "introduce", "invest", "invite", "island", "issue",
        "item", "itself", "job", "join", "journey", "joy", "judge", "jump", "just", "keep",
        "key", "keyboard", "kick", "kid", "kill", "kind", "king", "kitchen", "knee", "know",
        "knowledge", "lack", "lady", "lake", "land", "language", "large", "largely", "last", "late",
        "later", "laugh", "launch", "law", "lawyer", "lay", "lead", "leader", "learn", "least",
        "leave", "left", "leg", "legal", "less", "lesson", "let", "letter", "level", "library",
        "lie", "life", "lift", "light", "like", "likely", "limit", "line", "link", "list",
        "listen", "little", "live", "local", "lock", "long", "look", "lose", "loss", "lost",
        "lot", "loud", "love", "lovely", "low", "luck", "lucky", "lunch", "machine", "magazine",
        "magic", "mail", "main", "mainly", "maintain", "major", "majority", "make", "male", "man",
        "manage", "management", "manager", "manner", "many", "map", "mark", "market", "marry", "master",
        "match", "material", "matter", "maybe", "meal", "mean", "meaning", "measure", "media", "medical",
        "meet", "meeting", "member", "memory", "mention", "message", "metal", "method", "middle", "might",
        "mile", "milk", "million", "mind", "minute", "miss", "mistake", "mix", "mobile", "model",
        "modern", "moment", "money", "month", "mood", "moon", "more", "morning", "most", "mostly",
        "mother", "motion", "mountain", "mouse", "mouth", "move", "movement", "movie", "much", "music",
        "must", "myself", "name", "nation", "national", "natural", "nature", "near", "nearly", "necessary",
        "neck", "need", "negative", "neighbor", "neither", "network", "never", "new", "news", "next",
        "nice", "night", "nine", "nobody", "noise", "none", "normal", "normally", "north", "note",
        "nothing", "notice", "now", "number", "nurse", "object", "obvious", "obviously", "occasion", "occur",
        "ocean", "offer", "office", "officer", "official", "often", "okay", "old", "once", "one",
        "only", "open", "operate", "operation", "opinion", "opportunity", "option", "orange", "order", "ordinary",
        "organization", "original", "other", "otherwise", "outside", "over", "own", "owner", "pack", "package",
        "page", "pain", "paint", "pair", "paper", "parent", "park", "part", "particular", "particularly",
        "partner", "party", "pass", "past", "path", "patient", "pattern", "pay", "payment", "peace",
        "people", "perfect", "perform", "perhaps", "period", "person", "personal", "phone", "photo", "physical",
        "pick", "picture", "piece", "place", "plan", "plane", "planet", "plant", "play", "player",
        "please", "pleasure", "plenty", "plus", "pocket", "point", "police", "policy", "popular", "position",
        "positive", "possible", "post", "power", "powerful", "practice", "prepare", "present", "press", "pretty",
        "prevent", "price", "private", "probably", "problem", "process", "produce", "product", "professional", "program",
        "project", "promise", "protect", "prove", "provide", "public", "pull", "purpose", "push", "put",
        "quality", "question", "quick", "quickly", "quiet", "quite", "radio", "rain", "raise", "range",
        "rate", "rather", "reach", "read", "ready", "real", "reality", "realize", "really", "reason",
        "receive", "recent", "recently", "recommend", "recognize", "record", "red", "reduce", "reflect", "region",
        "regular", "relationship", "release", "remain", "remember", "remove", "repeat", "replace", "reply", "report",
        "represent", "request", "require", "research", "resource", "respect", "respond", "response", "rest", "result",
        "return", "review", "rich", "ride", "right", "ring", "rise", "risk", "river", "road",
        "rock", "role", "room", "round", "rule", "run", "safe", "safety", "same", "save",
        "say", "scene", "school", "science", "score", "screen", "search", "season", "seat", "second",
        "secret", "section", "security", "see", "seem", "select", "self", "sell", "send", "sense",
        "sentence", "separate", "serious", "serve", "service", "set", "seven", "several", "share", "sharp",
        "short", "should", "shoulder", "show", "side", "sign", "simple", "simply", "since", "sing",
        "single", "sister", "sit", "site", "situation", "size", "skill", "sleep", "small", "smart",
        "smile", "social", "society", "soft", "software", "solution", "some", "somebody", "someone", "something",
        "sometimes", "somewhere", "song", "soon", "sorry", "sound", "south", "space", "speak", "special",
        "specific", "speed", "spend", "sport", "spring", "square", "stage", "stand", "standard", "star",
        "start", "state", "station", "stay", "step", "still", "stock", "stop", "store", "story",
        "street", "strong", "student", "study", "stuff", "style", "subject", "success", "successful", "such",
        "suddenly", "suggest", "summer", "sun", "support", "sure", "surface", "system", "table", "take",
        "talk", "task", "tea", "teach", "teacher", "team", "technology", "tell", "term", "test",
        "text", "thank", "thanks", "that", "their", "them", "themselves", "then", "there", "these",
        "they", "thing", "think", "third", "this", "those", "though", "thought", "thousand", "three",
        "through", "throw", "time", "today", "together", "tomorrow", "tonight", "too", "top", "total",
        "touch", "toward", "town", "track", "trade", "train", "travel", "tree", "trip", "trouble",
        "true", "trust", "truth", "try", "turn", "twice", "two", "type", "under", "understand",
        "unit", "until", "upon", "use", "useful", "user", "usually", "value", "various", "very",
        "video", "view", "visit", "voice", "wait", "walk", "wall", "want", "warm", "watch",
        "water", "way", "wear", "weather", "week", "welcome", "well", "west", "what", "whatever",
        "when", "where", "whether", "which", "while", "white", "whole", "whose", "why", "wide",
        "wife", "will", "win", "wind", "window", "wish", "with", "within", "without", "woman",
        "wonder", "wonderful", "word", "work", "worker", "world", "worry", "worth", "would", "write",
        "writer", "wrong", "year", "yellow", "yes", "yesterday", "yet", "you", "young", "your",
        "yourself"
    };

    private void insertIntoTrie(String word) {
        if (TextUtils.isEmpty(word)) return;
        String lower = word.toLowerCase();
        TrieNode node = trieRoot;
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            TrieNode next = node.children.get(ch);
            if (next == null) {
                next = new TrieNode();
                node.children.put(ch, next);
            }
            node = next;
        }
        if (!node.words.contains(word)) {
            node.words.add(word);
        }
    }

    private void removeFromTrie(String word) {
        if (TextUtils.isEmpty(word)) return;
        String lower = word.toLowerCase();
        TrieNode node = trieRoot;
        for (int i = 0; i < lower.length(); i++) {
            node = node.children.get(lower.charAt(i));
            if (node == null) return;
        }
        node.words.remove(word);
    }

    private void rebuildTrie() {
        synchronized (dictLock) {
            trieRoot.children.clear();
            trieRoot.words.clear();
            for (String w : EN_BIG_DICTIONARY) {
                insertIntoTrie(w);
            }
            for (String w : userLearnedWords) {
                insertIntoTrie(w);
            }
        }
    }

    private List<String> queryTriePrefix(String prefixLower, int maxResults) {
        List<String> results = new ArrayList<>();
        synchronized (dictLock) {
            TrieNode node = trieRoot;
            for (int i = 0; i < prefixLower.length(); i++) {
                node = node.children.get(prefixLower.charAt(i));
                if (node == null) return results;
            }
            collectTrieWords(node, results, 60);
        }
        Collections.sort(results, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int scoreA = getWordRankScore(a);
                int scoreB = getWordRankScore(b);
                if (scoreB != scoreA) return Integer.compare(scoreB, scoreA);
                return Integer.compare(a.length(), b.length());
            }
        });
        if (results.size() > maxResults) {
            return new ArrayList<>(results.subList(0, maxResults));
        }
        return results;
    }

    private void collectTrieWords(TrieNode node, List<String> out, int cap) {
        if (out.size() >= cap) return;
        for (String w : node.words) {
            if (!out.contains(w)) out.add(w);
            if (out.size() >= cap) return;
        }
        for (TrieNode child : node.children.values()) {
            collectTrieWords(child, out, cap);
            if (out.size() >= cap) return;
        }
    }

    private int getWordRankScore(String w) {
        synchronized (dictLock) {
            Integer freq = userWordFrequency.get(w);
            if (freq != null) return 1000 + freq * 10;
            if (userLearnedWords.contains(w)) return 500;
        }
        return 10;
    }

    private double proximityEditCost(String typed, String candidate) {
        int m = typed.length();
        int n = candidate.length();
        if (Math.abs(m - n) > 1) return 99.0;

        double[][] dp = new double[m + 1][n + 1];
        for (int i = 0; i <= m; i++) dp[i][0] = i * 0.95;
        for (int j = 0; j <= n; j++) dp[0][j] = j * 0.95;

        for (int i = 1; i <= m; i++) {
            char ca = typed.charAt(i - 1);
            for (int j = 1; j <= n; j++) {
                char cb = candidate.charAt(j - 1);
                double subCost = 0.0;
                if (ca != cb) {
                    float[] pa = KEY_COORDS.get(ca);
                    float[] pb = KEY_COORDS.get(cb);
                    if (pa != null && pb != null) {
                        double dist = Math.hypot(pa[0] - pb[0], pa[1] - pb[1]);
                        if (dist <= 1.25) subCost = 0.45;
                        else if (dist <= 2.1) subCost = 0.85;
                        else subCost = 1.25;
                    } else {
                        subCost = 1.1;
                    }
                }
                double best = Math.min(dp[i - 1][j - 1] + subCost,
                              Math.min(dp[i - 1][j] + 0.95, dp[i][j - 1] + 0.95));
                if (i > 1 && j > 1 && ca == candidate.charAt(j - 2) && typed.charAt(i - 2) == cb) {
                    best = Math.min(best, dp[i - 2][j - 2] + 0.50);
                }
                dp[i][j] = best;
            }
        }
        return dp[m][n];
    }

    @Override
    public void onCreate() {
        super.onCreate();
        touchSlopPx = ViewConfiguration.get(this).getScaledTouchSlop();
        vibrator = (Vibrator) getApplicationContext().getSystemService(Context.VIBRATOR_SERVICE);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(livePrefListener);
        loadLanguages();
        loadUserMemory();
        rebuildTrie();
        loadRecentEmojis();
    }

    @Override
    public void onDestroy() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(livePrefListener);
        suggestionExecutor.shutdownNow();
        dismissPopupPreview();
        dismissQuickEmojiPopup();
        dismissLangPopup();
        super.onDestroy();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        isHoldingBackspace = false;
        activeRolloverCommit = null;
        activePressedKeyView = null;
        deleteLoopHandler.removeCallbacksAndMessages(null);
        dismissPopupPreview();
        dismissQuickEmojiPopup();
        dismissLangPopup();
        super.onFinishInputView(finishingInput);
    }

    private void loadRecentEmojis() {
        recentEmojis.clear();
        String saved = prefs.getString("saved_recent_emojis", "😀,😂,❤️,🔥,👍,🎉");
        for (String e : saved.split(",")) {
            if (!TextUtils.isEmpty(e.trim())) recentEmojis.add(e.trim());
        }
    }

    private void saveRecentEmoji(String em) {
        recentEmojis.remove(em);
        recentEmojis.add(0, em);
        if (recentEmojis.size() > 24) recentEmojis.remove(recentEmojis.size() - 1);
        prefs.edit().putString("saved_recent_emojis", TextUtils.join(",", recentEmojis)).apply();
        if (dynamicRecentEmoji) {
            activeDisplayEmoji = em;
        }
    }

    private void loadUserMemory() {
        synchronized (dictLock) {
            userLearnedWords.clear();
            userWordFrequency.clear();
            SharedPreferences backupPrefs = getSharedPreferences("NothingKeyboardPersistentMemory", MODE_PRIVATE);
            String savedWords = prefs.getString("user_learned_words_list", "");
            if (TextUtils.isEmpty(savedWords)) {
                savedWords = backupPrefs.getString("user_learned_words_list", "");
                if (!TextUtils.isEmpty(savedWords)) {
                    prefs.edit().putString("user_learned_words_list", savedWords).apply();
                }
            }
            if (!TextUtils.isEmpty(savedWords)) {
                for (String item : savedWords.split(";;;")) {
                    if (!TextUtils.isEmpty(item)) userLearnedWords.add(item);
                }
            }

            String savedFreq = prefs.getString("user_word_freq_map", "");
            if (TextUtils.isEmpty(savedFreq)) {
                savedFreq = backupPrefs.getString("user_word_freq_map", "");
            }
            if (!TextUtils.isEmpty(savedFreq)) {
                for (String pair : savedFreq.split(";;;")) {
                    int sep = pair.lastIndexOf("::");
                    if (sep > 0) {
                        String wKey = pair.substring(0, sep);
                        try {
                            int count = Integer.parseInt(pair.substring(sep + 2));
                            userWordFrequency.put(wKey, count);
        recordLangRecentWord(wKey);
                        } catch (Exception ignored) {}
                    }
                }
            }
        }
    }

    private void recordLangBigram(String prevWord, String nextWord) {
        if (prevWord == null || nextWord == null) return;
        String p = prevWord.trim().toLowerCase();
        String n = nextWord.trim();
        if (p.isEmpty() || n.isEmpty()) return;
        String lang = (currentLanguage != null && !currentLanguage.isEmpty()) ? currentLanguage : "en";
        String key = "lang_bi_" + lang;
        String raw = prefs.getString(key, "");
        String pairPrefix = p + "->" + n + "::";
        java.util.List<String> out = new java.util.ArrayList<>();
        int count = 1;
        if (!raw.isEmpty()) {
            for (String item : raw.split(";;;")) {
                if (item.startsWith(pairPrefix)) {
                    try { count = Integer.parseInt(item.substring(pairPrefix.length())) + 1; } catch (Exception ignored) {}
                } else if (!item.isEmpty()) {
                    out.add(item);
                }
            }
        }
        out.add(0, pairPrefix + count);
        if (out.size() > 120) out = out.subList(0, 120);
        prefs.edit().putString(key, TextUtils.join(";;;", out)).apply();
    }

    private List<String> getLangNextWords(String prevWord, int limit) {
        List<String> res = new ArrayList<>();
        if (prevWord == null || prevWord.trim().isEmpty()) return res;
        String p = prevWord.trim().toLowerCase() + "->";
        String lang = (currentLanguage != null && !currentLanguage.isEmpty()) ? currentLanguage : "en";
        String raw = prefs.getString("lang_bi_" + lang, "");
        if (raw == null || raw.isEmpty()) return res;
        final java.util.Map<String, Integer> scores = new java.util.HashMap<>();
        final List<String> order = new ArrayList<>();
        for (String item : raw.split(";;;")) {
            if (item.startsWith(p)) {
                String rest = item.substring(p.length());
                String[] parts = rest.split("::");
                if (parts.length == 2 && !parts[0].isEmpty()) {
                    try {
                        int cnt = Integer.parseInt(parts[1]);
                        if (cnt >= 2) {
                            order.add(parts[0]);
                            scores.put(parts[0], cnt);
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        List<String> ranked = new ArrayList<>(order);
        java.util.Collections.sort(ranked, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                int sA = scores.get(a) * 3 + Math.max(0, 10 - order.indexOf(a));
                int sB = scores.get(b) * 3 + Math.max(0, 10 - order.indexOf(b));
                return Integer.compare(sB, sA);
            }
        });
        for (int i = 0; i < Math.min(limit, ranked.size()); i++) res.add(ranked.get(i));
        return res;
    }

    private void recordLangRecentWord(String w) {
        if (w == null || w.trim().isEmpty()) return;
        String word = w.trim();
        try {
            String[] _lt = extractLastTwoFinishedWords();
            if (_lt != null && _lt.length > 1 && _lt[1] != null && !_lt[1].isEmpty() && !_lt[1].equalsIgnoreCase(word)) {
                recordLangBigram(_lt[1], word);
            }
        } catch (Exception ignored) {}
        String lang = (currentLanguage != null && !currentLanguage.isEmpty()) ? currentLanguage : "en";
        String key = "lang_recent_" + lang;
        String raw = prefs.getString(key, "");
        java.util.LinkedHashMap<String, Integer> map = new java.util.LinkedHashMap<>();
        int newCount = 1;
        if (!raw.isEmpty()) {
            for (String item : raw.split(";;;")) {
                String[] parts = item.split("::");
                if (parts.length == 2 && !parts[0].isEmpty()) {
                    try {
                        int c = Integer.parseInt(parts[1]);
                        if (parts[0].equals(word)) newCount = c + 1;
                        else map.put(parts[0], c);
                    } catch (Exception ignored) {}
                }
            }
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(word + "::" + newCount);
        int kept = 1;
        for (java.util.Map.Entry<String, Integer> e : map.entrySet()) {
            if (kept >= 60) break;
            out.add(e.getKey() + "::" + e.getValue());
            kept++;
        }
        prefs.edit().putString(key, TextUtils.join(";;;", out)).apply();
    }

    private List<String> getTopLangWords(int limit) {
        List<String> res = new ArrayList<>();
        String lang = (currentLanguage != null && !currentLanguage.isEmpty()) ? currentLanguage : "en";
        String raw = prefs.getString("lang_recent_" + lang, "");
        if (raw == null || raw.isEmpty()) return res;
        final List<String> order = new ArrayList<>();
        final java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (String item : raw.split(";;;")) {
            String[] parts = item.split("::");
            if (parts.length == 2 && !parts[0].isEmpty()) {
                try {
                    int cnt = Integer.parseInt(parts[1]);
                    if (cnt >= 1) {
                        order.add(parts[0]);
                        counts.put(parts[0], cnt);
                    }
                } catch (Exception ignored) {}
            }
        }
        List<String> ranked = new ArrayList<>(order);
        java.util.Collections.sort(ranked, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                int scoreA = counts.get(a) * 2 + Math.max(0, 20 - order.indexOf(a));
                int scoreB = counts.get(b) * 2 + Math.max(0, 20 - order.indexOf(b));
                return Integer.compare(scoreB, scoreA);
            }
        });
        for (int i = 0; i < Math.min(limit, ranked.size()); i++) res.add(ranked.get(i));
        return res;
    }

    private void sendPcKeyEvent(int keyCode, int metaState) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        ic.sendKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, keyCode, 0, metaState));
        ic.sendKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, keyCode, 0, metaState));
    }

    private boolean handlePcShortcutIfActive(String rawText) {
        if (!isCtrlActive && !isAltActive && !isModeHoldCtrl) return false;
        if (rawText == null || rawText.trim().length() != 1) return false;
        char ch = Character.toLowerCase(rawText.trim().charAt(0));
        boolean ctrl = isCtrlActive || isModeHoldCtrl;
        boolean alt = isAltActive;
        if (isModeHoldCtrl) modeHoldUsedForShortcut = true;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return true;
        int meta = 0;
        if (ctrl) meta |= android.view.KeyEvent.META_CTRL_ON | android.view.KeyEvent.META_CTRL_LEFT_ON;
        if (alt) meta |= android.view.KeyEvent.META_ALT_ON | android.view.KeyEvent.META_ALT_LEFT_ON;
        if (ctrl && !alt) {
            if (ch == 'c') { if (!ic.performContextMenuAction(android.R.id.copy)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_C, meta); }
            else if (ch == 'v') {
                if (!ic.performContextMenuAction(android.R.id.paste)) {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                        CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                        if (clip != null && clip.length() > 0) ic.commitText(clip, 1);
                    }
                }
            }
            else if (ch == 'x') { if (!ic.performContextMenuAction(android.R.id.cut)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_X, meta); }
            else if (ch == 'a') { if (!ic.performContextMenuAction(android.R.id.selectAll)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_A, meta); }
            else if (ch == 'z') { if (!ic.performContextMenuAction(android.R.id.undo)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_Z, meta); }
            else if (ch == 'y') { if (!ic.performContextMenuAction(android.R.id.redo)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_Y, meta); }
            else if (ch >= 'a' && ch <= 'z') { sendPcKeyEvent(android.view.KeyEvent.KEYCODE_A + (ch - 'a'), meta); }
            else if (ch >= '0' && ch <= '9') { sendPcKeyEvent(android.view.KeyEvent.KEYCODE_0 + (ch - '0'), meta); }
        } else {
            if (ch >= 'a' && ch <= 'z') { sendPcKeyEvent(android.view.KeyEvent.KEYCODE_A + (ch - 'a'), meta); }
            else if (ch >= '0' && ch <= '9') { sendPcKeyEvent(android.view.KeyEvent.KEYCODE_0 + (ch - '0'), meta); }
        }
        if (isCtrlActive || isAltActive) {
            isCtrlActive = false;
            isAltActive = false;
            updatePcModeRow();
        }
        return true;
    }

    private void updatePcModeRow() {
        if (pcModeRow == null) return;
        pcModeRow.removeAllViews();
        if (!isPcMode) {
            pcModeRow.setVisibility(View.GONE);
            return;
        }
        pcModeRow.setVisibility(View.VISIBLE);
        String[] labels = new String[]{"ESC", "TAB", "CTRL", "ALT", "\u2190", "\u2191", "\u2193", "\u2192"};
        for (final String lbl : labels) {
            boolean active = ("CTRL".equals(lbl) && isCtrlActive) || ("ALT".equals(lbl) && isAltActive);
            Button b = createToolbarChip(lbl, active ? colActionKey : colKeyNormal, active ? colActionText : colKeyText);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            lp.setMargins(2, 2, 2, 2);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    int meta = 0;
                    if (isCtrlActive || isModeHoldCtrl) meta |= android.view.KeyEvent.META_CTRL_ON | android.view.KeyEvent.META_CTRL_LEFT_ON;
                    if (isAltActive) meta |= android.view.KeyEvent.META_ALT_ON | android.view.KeyEvent.META_ALT_LEFT_ON;
                    if ("CTRL".equals(lbl)) { isCtrlActive = !isCtrlActive; updatePcModeRow(); return; }
                    if ("ALT".equals(lbl)) { isAltActive = !isAltActive; updatePcModeRow(); return; }
                    if ("ESC".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_ESCAPE, meta);
                    else if ("TAB".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_TAB, meta);
                    else if ("\u2190".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_LEFT, meta);
                    else if ("\u2191".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_UP, meta);
                    else if ("\u2193".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_DOWN, meta);
                    else if ("\u2192".equals(lbl)) sendPcKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, meta);
                    if (isCtrlActive || isAltActive) { isCtrlActive = false; isAltActive = false; updatePcModeRow(); }
                }
            });
            pcModeRow.addView(b);
        }
    }

    private void persistLearnedWords() {
        suggestionExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final String serialized;
                final String freqSerialized;
                synchronized (dictLock) {
                    serialized = TextUtils.join(";;;", userLearnedWords);
                    List<String> freqEntries = new ArrayList<>();
                    for (Map.Entry<String, Integer> entry : userWordFrequency.entrySet()) {
                        freqEntries.add(entry.getKey() + ":" + entry.getValue());
                    }
                    freqSerialized = TextUtils.join(";;;", freqEntries);
                }
                prefs.edit()
                    .putString("user_learned_words_list", serialized)
                    .putString("user_word_freq_map", freqSerialized)
                    .apply();
                getSharedPreferences("NothingKeyboardPersistentMemory", MODE_PRIVATE).edit()
                    .putString("user_learned_words_list", serialized)
                    .putString("user_word_freq_map", freqSerialized)
                    .apply();
            }
        });
    }

    private void removeLearnedWord(String wordToRemove) {
        if (TextUtils.isEmpty(wordToRemove)) return;
        boolean removed;
        synchronized (dictLock) {
            pendingWordCounts.remove(wordToRemove);
            userWordFrequency.remove(wordToRemove);
            removed = userLearnedWords.remove(wordToRemove);
            if (removed) removeFromTrie(wordToRemove);
        }
        if (removed) persistLearnedWords();
    }

    private void rememberWord(String raw, boolean forceLearn) {
        if (raw == null || isSensitiveField()) return;
        String w = raw.trim();
        if (w.length() < 2 || w.length() > 30) return;

        boolean shouldPersist = false;
        synchronized (dictLock) {
            if (userLearnedWords.contains(w) || forceLearn) {
                userLearnedWords.remove(w);
                userLearnedWords.add(w);
                String lowW = w.toLowerCase();
                if (!lowW.equals(w) && !userLearnedWords.contains(lowW)) {
                    userLearnedWords.add(lowW);
                    insertIntoTrie(lowW);
                }
                insertIntoTrie(w);
                int currentCount = userWordFrequency.containsKey(w) ? userWordFrequency.get(w) : 1;
                userWordFrequency.put(w, currentCount + 1);
        recordLangRecentWord(w);
                pendingWordCounts.remove(w);
                lastAutoLearnedWord = null;
                if (userLearnedWords.size() > 2500) {
                    boolean isEnCap = (currentLanguage == null || currentLanguage.isEmpty() || currentLanguage.startsWith("en"));
                    int enCount = 0, otherCount = 0;
                    String oldestEn = null, oldestOther = null;
                    for (String lw : userLearnedWords) {
                        boolean ascii = true;
                        for (int ci = 0; ci < lw.length(); ci++) {
                            if (lw.charAt(ci) >= 128) { ascii = false; break; }
                        }
                        if (ascii) {
                            enCount++;
                            if (oldestEn == null) oldestEn = lw;
                        } else {
                            otherCount++;
                            if (oldestOther == null) oldestOther = lw;
                        }
                    }
                    if (isEnCap && enCount > 5000 && oldestEn != null) {
                        userLearnedWords.remove(oldestEn);
                        userWordFrequency.remove(oldestEn);
                        removeFromTrie(oldestEn);
                    } else if (!isEnCap && otherCount > 2500 && oldestOther != null) {
                        userLearnedWords.remove(oldestOther);
                        userWordFrequency.remove(oldestOther);
                        removeFromTrie(oldestOther);
                    }
                }
                shouldPersist = true;
            } else {
                int seen = pendingWordCounts.containsKey(w) ? pendingWordCounts.get(w) : 0;
                if (seen + 1 >= 2) {
                    pendingWordCounts.remove(w);
                    userLearnedWords.add(w);
                String lowW = w.toLowerCase();
                if (!lowW.equals(w) && !userLearnedWords.contains(lowW)) {
                    userLearnedWords.add(lowW);
                    insertIntoTrie(lowW);
                }
                    insertIntoTrie(w);
                    userWordFrequency.put(w, 2);
        recordLangRecentWord(w);
                lastAutoLearnedWord = null;
                    shouldPersist = true;
                } else {
                    pendingWordCounts.put(w, 1);
                }
            }

            String lower = w.toLowerCase();
            if (!TextUtils.isEmpty(previousFinishedWord) && !previousFinishedWord.equalsIgnoreCase(lower)) {
                List<String> biList = userLearnedBigrams.get(previousFinishedWord);
                if (biList == null) biList = new ArrayList<>();
                biList.remove(w);
                biList.add(0, w);
                while (biList.size() > 5) biList.remove(biList.size() - 1);
                userLearnedBigrams.put(previousFinishedWord, biList);

                if (!TextUtils.isEmpty(prevPrevFinishedWord)) {
                    String triKey = prevPrevFinishedWord + " " + previousFinishedWord;
                    List<String> triList = userLearnedTrigrams.get(triKey);
                    if (triList == null) triList = new ArrayList<>();
                    triList.remove(w);
                    triList.add(0, w);
                    while (triList.size() > 4) triList.remove(triList.size() - 1);
                    userLearnedTrigrams.put(triKey, triList);
                }
            }
            prevPrevFinishedWord = previousFinishedWord;
            previousFinishedWord = lower;
        }

        if (shouldPersist) {
            persistLearnedWords();
        }
    }

    private boolean isSensitiveField() {
        EditorInfo ei = getCurrentInputEditorInfo();
        if (ei == null) return false;
        int cls = ei.inputType & InputType.TYPE_MASK_CLASS;
        int variation = ei.inputType & InputType.TYPE_MASK_VARIATION;
        if ((ei.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return true;
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                   variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                   variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        if (cls == InputType.TYPE_CLASS_NUMBER) {
            return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return false;
    }

    private void loadLanguages() {
        String saved = prefs.getString("active_languages", "en,mr,hi");
        activeLanguageSlots.clear();
        for (String s : saved.split(",")) {
            String clean = s.trim();
            if (!TextUtils.isEmpty(clean) && !activeLanguageSlots.contains(clean)) {
                activeLanguageSlots.add(clean);
            }
            if (activeLanguageSlots.size() >= 3) break;
        }
        if (activeLanguageSlots.isEmpty()) activeLanguageSlots.add("en");

        currentLanguage = prefs.getString("ime_active_language", prefs.getString("current_language", activeLanguageSlots.get(0)));
        currentLanguageIndex = activeLanguageSlots.indexOf(currentLanguage);
        if (currentLanguageIndex < 0) {
            currentLanguageIndex = 0;
            currentLanguage = activeLanguageSlots.get(0);
        }
    }

    private String getLanguageDisplayName(String code) {
        switch (code) {
            case "en": return "ENGLISH (US)";
            case "en_gb": return "ENGLISH (UK)";
            case "mr": return "MARATHI (मराठी)";
            case "hi": return "HINDI (हिन्दी)";
            case "sa": return "SANSKRIT (संस्कृत)";
            case "ne": return "NEPALI (नेपाली)";
            case "ta": return "TAMIL (தமிழ்)";
            case "te": return "TELUGU (తెలుగు)";
            case "kn": return "KANNADA (ಕನ್ನಡ)";
            case "ml": return "MALAYALAM (മലയാളം)";
            case "gu": return "GUJARATI (ગુજરાતી)";
            case "pa": return "PUNJABI (ਪੰਜਾਬੀ)";
            case "bn": return "BENGALI (বাংলা)";
            case "as": return "ASSAMESE (অসমীয়া)";
            case "or": return "ODIA (ଓଡ଼ିଆ)";
            case "ur": return "URDU (اردو)";
            case "ar": return "ARABIC (العربية)";
            case "ru": return "RUSSIAN (Русский)";
            case "el": return "GREEK (Ελληνικά)";
            case "de": return "GERMAN (Deutsch)";
            case "fr": return "FRENCH (Français)";
            case "es": return "SPANISH (Español)";
            default: return code.toUpperCase();
        }
    }

    private void showLanguageSwitchPopup(View anchor, String langCode) {
        dismissLangPopup();
        try {
            TextView tv = new TextView(this);
            tv.setText("🌐 " + getLanguageDisplayName(langCode));
            tv.setTextColor(colKeyText);
            tv.setTextSize(13);
            if (activeFont != null) tv.setTypeface(activeFont, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(32, 18, 32, 18);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(colKeyNormal);
            bg.setCornerRadius(28);
            bg.setStroke(2, colActionKey);
            tv.setBackground(bg);

            langPopup = new PopupWindow(tv, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false);
            langPopup.setTouchable(false);
            langPopup.setOutsideTouchable(true);
            langPopup.showAtLocation(rootLayout != null ? rootLayout : anchor, Gravity.CENTER, 0, -40);

            langPopupHandler.removeCallbacks(langPopupDismissRunnable);
            langPopupHandler.postDelayed(langPopupDismissRunnable, 1200);
        } catch (Exception ignored) {}
    }

    private void dismissLangPopup() {
        try {
            langPopupHandler.removeCallbacks(langPopupDismissRunnable);
            if (langPopup != null && langPopup.isShowing()) {
                langPopup.dismiss();
            }
        } catch (Exception ignored) {}
    }

    private void cycleToNextLanguage(View anchorView) {
        if (activeLanguageSlots.size() <= 1) {
            showLanguageSwitchPopup(anchorView, currentLanguage);
            return;
        }
        currentLanguageIndex = (currentLanguageIndex + 1) % activeLanguageSlots.size();
        currentLanguage = activeLanguageSlots.get(currentLanguageIndex);
        prefs.edit().putString("ime_active_language", currentLanguage).apply();
        isJaPage2 = false;
        hasPressedIndicConsonant = false;

        vibrateHardware(35, null);
        playKeyFeedback(AudioManager.FX_KEY_CLICK, null);
        showLanguageSwitchPopup(anchorView, currentLanguage);
        renderKeyboard();
        updateSuggestions();
    }

    private int resolveKeyBackgroundColor(int baseColor) {
        int alpha = (int) (keyDensityAlpha * 255.0f);
        return Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor));
    }

    private void reloadConfig() {
        if (prefs == null) prefs = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
        showNumberRow = prefs.getBoolean("show_number_row", true);
        showCommaButton = prefs.getBoolean("show_comma_button", true);
        showEmojiButton = prefs.getBoolean("show_emoji_button", true);
        showBarIcons = prefs.getBoolean("show_bar_icons", true);
        loadImeUiStrings();
        sendStyledFont = prefs.getBoolean("send_styled_font", true);
        showKeyPopup = prefs.getBoolean("show_key_popup", true);
        autoCapsEnabled = prefs.getBoolean("auto_caps_enabled", true);
        soundEnabled = prefs.getBoolean("sound_enabled", false);
        soundVolume = prefs.getFloat("sound_volume", 0.6f);
        vibeDuration = prefs.getBoolean("vibe_enabled", false) ? prefs.getInt("vibe_time", 35) : 0;
        showKeyBorders = prefs.getBoolean("key_borders", false);
        keyStrokeWidth = prefs.getInt("key_stroke_width", 1);
        keyFontSize = prefs.getInt("font_size", 23);
        hintFontSize = prefs.getInt("hint_font_size", 12);
        emojiFontSize = prefs.getInt("emoji_font_size", 28);
        keySpacingH = prefs.getInt("key_spacing_h", 10);
        keySpacingV = prefs.getInt("key_spacing_v", 10);
        keyDensityAlpha = prefs.getFloat("key_density_alpha", 1.0f);

        keyHeight = Math.max(MIN_KEY_HEIGHT, Math.min(MAX_KEY_HEIGHT, prefs.getInt("key_height", 130)));
        longPressDelay = prefs.getInt("long_press_delay", 350);
        keyShape = prefs.getString("key_shape", "pill");
        fontStyle = prefs.getString("font_style", "dot");
        oneHandedMode = prefs.getString("one_handed_mode", "off");
        smartTypoFix = true;

        dynamicRecentEmoji = prefs.getBoolean("dynamic_recent_emoji", true);
        String locked = prefs.getString("locked_emoji", "");
        if (!dynamicRecentEmoji && !TextUtils.isEmpty(locked)) {
            activeDisplayEmoji = locked;
        } else if (!recentEmojis.isEmpty()) {
            activeDisplayEmoji = recentEmojis.get(0);
        } else {
            activeDisplayEmoji = "☺";
        }

        loadLanguages();
        loadUserMemory();
        rebuildTrie();

        String selectedTheme = prefs.getString("selected_theme", "default");
        isCustomBackground = selectedTheme.startsWith("custom") || selectedTheme.startsWith("pic_");

        if ("default".equals(selectedTheme)) {
            int currentNightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            boolean isSystemNight = (currentNightMode != Configuration.UI_MODE_NIGHT_NO);

            if (isSystemNight) {
                colBg = Color.parseColor("#080808");
                colKeyNormal = Color.parseColor("#151515");
                colKeyText = Color.parseColor("#F5F5F5");
                colHintText = Color.parseColor("#707070");
                colStroke = Color.parseColor("#4A4A4A");
            } else {
                colBg = Color.parseColor("#F5F5F7");
                colKeyNormal = Color.parseColor("#FFFFFF");
                colKeyText = Color.parseColor("#121212");
                colHintText = Color.parseColor("#8E8E93");
                colStroke = Color.parseColor("#D0D0D8");
            }
        } else {
            String themeBgHex = prefs.getString("theme_bg_color", "#080808");
            String themeKeyHex = prefs.getString("theme_key_color", "#151515");
            String themeTextHex = prefs.getString("theme_text_color", "#F5F5F5");

            try {
                colBg = Color.parseColor(themeBgHex);
                colKeyNormal = Color.parseColor(themeKeyHex);
                colKeyText = Color.parseColor(themeTextHex);
                colHintText = Color.parseColor("#707070");
                colStroke = Color.parseColor("#4A4A4A");
            } catch (Exception e) {
                colBg = Color.parseColor("#080808");
                colKeyNormal = Color.parseColor("#151515");
                colKeyText = Color.parseColor("#F5F5F5");
                colHintText = Color.parseColor("#707070");
                colStroke = Color.parseColor("#4A4A4A");
            }
        }

        String userLetterColor = prefs.getString("letter_color", "default");
        if (!"default".equals(userLetterColor)) {
            try { colKeyText = Color.parseColor(userLetterColor); } catch (Exception ignored) {}
        }

        colKeyNormal = resolveKeyBackgroundColor(colKeyNormal);

        String userAccent = prefs.getString("accent_color", "#D71921");
        if ("transparent".equalsIgnoreCase(userAccent)) {
            colActionKey = Color.TRANSPARENT;
        } else {
            try { colActionKey = Color.parseColor(userAccent); } catch (Exception e) { colActionKey = Color.parseColor("#D71921"); }
        }
        colActionText = Color.WHITE;

        String userShiftBg = prefs.getString("shift_key_color", "default");
        if ("default".equals(userShiftBg)) {
            colShiftKey = colActionKey;
        } else if ("transparent".equalsIgnoreCase(userShiftBg)) {
            colShiftKey = Color.TRANSPARENT;
        } else {
            try { colShiftKey = Color.parseColor(userShiftBg); } catch (Exception e) { colShiftKey = colActionKey; }
        }
        colShiftText = Color.WHITE;

        String userDelBg = prefs.getString("del_key_bg", "default");
        if ("default".equals(userDelBg)) {
            colDeleteKey = colKeyNormal;
        } else if ("transparent".equalsIgnoreCase(userDelBg)) {
            colDeleteKey = Color.TRANSPARENT;
        } else {
            try { colDeleteKey = Color.parseColor(userDelBg); } catch (Exception e) { colDeleteKey = colKeyNormal; }
        }

        String userDelSym = prefs.getString("del_symbol_color", "#D71921");
        try { colDeleteText = Color.parseColor(userDelSym); } catch (Exception e) { colDeleteText = Color.parseColor("#D71921"); }

        resolveTypeface();
        setupKeyPopup();
    }

    private void resolveTypeface() {
        try {
            switch (fontStyle) {
                case "mono": activeFont = Typeface.MONOSPACE; break;
                case "sans": activeFont = Typeface.SANS_SERIF; break;
                case "serif": activeFont = Typeface.SERIF; break;
                case "bold_sans": activeFont = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); break;
                case "casual": activeFont = Typeface.create("casual", Typeface.NORMAL); break;
                case "simple":
                case "circled_dot":
                case "braille":
                case "gothic":
                case "double_struck":
                    activeFont = Typeface.SANS_SERIF;
                    break;
                case "bold_italic": activeFont = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC); break;
                case "fullwidth":
                case "small_caps":
                case "squared":
                    activeFont = Typeface.SANS_SERIF;
                    break;
            case "dot":
                    try {
                        android.content.SharedPreferences _dp = getSharedPreferences("NothingKeyboardPrefs", MODE_PRIVATE);
                        int _dw = _dp.getInt("doto_weight", 600);
                        int _dr = _dp.getInt("doto_round", 100);
                        Typeface _tf = null;
                        if (android.os.Build.VERSION.SDK_INT >= 26) {
                            _tf = new Typeface.Builder(getAssets(), "fonts/doto.ttf")
                                    .setFontVariationSettings("'wght' " + _dw + ", 'ROND' " + _dr)
                                    .build();
                        }
                        activeFont = (_tf != null) ? _tf : Typeface.createFromAsset(getAssets(), "fonts/doto.ttf");
                    }
                    catch (Exception ex) { activeFont = Typeface.MONOSPACE; }
                    break;
            }
        } catch (Exception e) {
            activeFont = Typeface.MONOSPACE;
        }
    }

    private String transformTextForSelectedFont(String input) {
        if (!sendStyledFont || isSymbols || isSensitiveField() || TextUtils.isEmpty(input)) return input;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            sb.append(mapCharToUnicodeFont(c, fontStyle));
        }
        return sb.toString();
    }

    private String mapCharToUnicodeFont(char c, String style) {
        if (style == null) return String.valueOf(c);
        switch (style) {
            case "dot":
                return String.valueOf(c);
            case "simple":
            case "mono":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D670 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D68A + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7F6 + (c - 48)));
                if ("simple".equals(style)) {
                    switch (c) {
                        case 33: return "！"; case 63: return "？"; case 64: return "＠"; case 35: return "＃";
                        case 36: return "＄"; case 37: return "％"; case 38: return "＆"; case 42: return "＊";
                        case 40: return "（"; case 41: return "）"; case 45: return "－"; case 43: return "＋";
                        case 61: return "＝"; case 47: return "／"; case 58: return "："; case 59: return "；";
                        case 44: return "，"; case 46: return "．"; case 95: return "＿"; case 34: return "＂";
                        case 39: return "＇"; case 126: return "～"; case 60: return "＜"; case 62: return "＞";
                        case 123: return "｛"; case 125: return "｝"; case 91: return "［"; case 93: return "］";
                    }
                }
                break;
            case "circled_dot":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x24B6 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x24D0 + (c - 97)));
                if (c >= 49 && c <= 57) return new String(Character.toChars(0x2460 + (c - 49)));
                if (c == 48) return "⓪";
                break;
            case "braille":
                String[] brAlpha = {"⠁","⠃","⠉","⠙","⠑","⠋","⠛","⠓","⠊","⠚","⠅","⠇","⠍","⠝","⠕","⠏","⠟","⠗","⠎","⠞","⠥","⠧","⠺","⠭","⠽","⠵"};
                String[] brDigits = {"⠚","⠁","⠃","⠉","⠙","⠑","⠋","⠛","⠓","⠊"};
                if (c >= 65 && c <= 90) return brAlpha[c - 65];
                if (c >= 97 && c <= 122) return brAlpha[c - 97];
                if (c >= 48 && c <= 57) return brDigits[c - 48];
                break;
            case "serif":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D400 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D41A + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7CE + (c - 48)));
                break;
            case "bold_sans":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D5D4 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D5EE + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7EC + (c - 48)));
                break;
            case "casual":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D4D0 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D4EA + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7CE + (c - 48)));
                switch (c) {
                    case 33: return "！"; case 63: return "？"; case 64: return "＠"; case 35: return "＃";
                    case 36: return "＄"; case 37: return "％"; case 38: return "＆"; case 42: return "＊";
                    case 40: return "（"; case 41: return "）"; case 45: return "－"; case 43: return "＋";
                    case 61: return "＝"; case 47: return "／"; case 58: return "："; case 59: return "；";
                    case 44: return "，"; case 46: return "．";
                }
                break;
            case "gothic":
                if (c >= 65 && c <= 90) {
                    if (c == 67) return "ℭ"; if (c == 72) return "ℌ"; if (c == 73) return "ℑ"; if (c == 82) return "ℜ"; if (c == 90) return "ℨ";
                    return new String(Character.toChars(0x1D504 + (c - 65)));
                }
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D51E + (c - 97)));
                break;
            case "double_struck":
                if (c >= 65 && c <= 90) {
                    if (c == 67) return "ℂ"; if (c == 72) return "ℍ"; if (c == 78) return "ℕ"; if (c == 80) return "ℙ"; if (c == 81) return "ℚ"; if (c == 82) return "ℝ"; if (c == 90) return "ℤ";
                    return new String(Character.toChars(0x1D538 + (c - 65)));
                }
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D552 + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7D8 + (c - 48)));
                break;
            case "bold_italic":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D63C + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D656 + (c - 97)));
                break;
            case "fullwidth":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0xFF21 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0xFF41 + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0xFF10 + (c - 48)));
                break;
            case "small_caps":
                String[] sc = {"ᴀ","ʙ","ᴄ","ᴅ","ᴇ","ꜰ","ɢ","ʜ","ɪ","ᴊ","ᴋ","ʟ","ᴍ","ɴ","ᴏ","ᴘ","ǫ","ʀ","ꜱ","ᴛ","ᴜ","ᴠ","ᴡ","x","ʏ","ᴢ"};
                if (c >= 97 && c <= 122) return sc[c - 97];
                if (c >= 65 && c <= 90) return sc[c - 65];
                break;
            case "squared":
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1F130 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1F130 + (c - 97)));
                break;
            case "sans":
            default:
                if (c >= 65 && c <= 90) return new String(Character.toChars(0x1D5A0 + (c - 65)));
                if (c >= 97 && c <= 122) return new String(Character.toChars(0x1D5BA + (c - 97)));
                if (c >= 48 && c <= 57) return new String(Character.toChars(0x1D7E2 + (c - 48)));
                break;
        }
        return String.valueOf(c);
    }
    private float[] getResolvedCornerRadii() {
        switch (keyShape) {
            case "heart": return new float[]{24, 24, 24, 24, 4, 4, 4, 4};
            case "sharp": return new float[]{0, 0, 0, 0, 0, 0, 0, 0};
            case "pill": return new float[]{36, 36, 36, 36, 36, 36, 36, 36};
            case "deep20": return new float[]{20, 20, 20, 20, 20, 20, 20, 20};
            case "squircle": return new float[]{26, 26, 26, 26, 26, 26, 26, 26};
            case "stadium": return new float[]{44, 44, 44, 44, 44, 44, 44, 44};
            case "circle": return new float[]{55, 55, 55, 55, 55, 55, 55, 55};
            case "diamond": return new float[]{32, 4, 32, 4, 32, 4, 32, 4};
            case "hexagon": return new float[]{18, 18, 18, 18, 18, 18, 18, 18};
            case "leaf": return new float[]{34, 4, 34, 4, 34, 4, 34, 4};
            case "bevel": return new float[]{8, 8, 8, 8, 28, 28, 28, 28};
            case "round":
            default:
                float r = (keySpacingH >= 6) ? 18 : 12;
                return new float[]{r, r, r, r, r, r, r, r};
        }
    }

    private void applyErgonomicSuggestionBarStyle() {
        if (suggestionRow == null) return;
        if (isCustomBackground) {
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor(Color.argb(140, Color.red(colBg), Color.green(colBg), Color.blue(colBg)));
            barBg.setCornerRadius(16);
            suggestionRow.setBackground(barBg);
        } else {
            suggestionRow.setBackgroundColor(colBg);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 116);
        lp.setMargins(6, 2, 6, 4);
        suggestionRow.setLayoutParams(lp);
    }

    private void setupKeyPopup() {
        dismissPopupPreview();
        popupText = new TextView(this);
        popupText.setTextColor(colKeyText);
        popupText.setTextSize(keyFontSize + 8);
        popupText.setGravity(Gravity.CENTER);
        if (activeFont != null) popupText.setTypeface(activeFont);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colKeyNormal);
        bg.setCornerRadii(getResolvedCornerRadii());
        bg.setStroke(2, colActionKey);
        popupText.setBackground(bg);

        previewPopup = new PopupWindow(popupText, 115, 145);
        previewPopup.setTouchable(false);
        previewPopup.setOutsideTouchable(true);
    }

    @Override
    public View onCreateInputView() {
        reloadConfig();
        rootFrame = new FrameLayout(this);

        bgImageView = new ImageView(this);
        bgImageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rootFrame.addView(bgImageView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(isCustomBackground ? Color.TRANSPARENT : colBg);
        rootLayout.setHapticFeedbackEnabled(true);

        quickToolbarRow = new LinearLayout(this);
        quickToolbarRow.setOrientation(LinearLayout.HORIZONTAL);
        quickToolbarRow.setGravity(Gravity.CENTER_VERTICAL);
        quickToolbarRow.setPadding(8, 4, 8, 2);
        rootLayout.addView(quickToolbarRow);

        resizeControlRow = new LinearLayout(this);
        resizeControlRow.setOrientation(LinearLayout.HORIZONTAL);
        resizeControlRow.setGravity(Gravity.CENTER);
        resizeControlRow.setPadding(8, 4, 8, 4);
        resizeControlRow.setVisibility(View.GONE);
        rootLayout.addView(resizeControlRow);

        suggestionRow = new LinearLayout(this);
        suggestionRow.setOrientation(LinearLayout.HORIZONTAL);
        suggestionRow.setGravity(Gravity.CENTER_VERTICAL);
        applyErgonomicSuggestionBarStyle();
        rootLayout.addView(suggestionRow);
        pcModeRow = new LinearLayout(this);
        pcModeRow.setOrientation(LinearLayout.HORIZONTAL);
        pcModeRow.setPadding(4, 2, 4, 2);
        pcModeRow.setVisibility(View.GONE);
        rootLayout.addView(pcModeRow);

        keyboardLayout = new LinearLayout(this);
        keyboardLayout.setOrientation(LinearLayout.VERTICAL);
        keyboardLayout.setPadding(4, 4, 4, 16);
        rootLayout.addView(keyboardLayout);

        rootFrame.addView(rootLayout, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        applyBackgroundPhoto();
        evaluateAutoCaps();
        updateSuggestions();
        renderKeyboard();
        return rootFrame;
    }

    private void applyBackgroundPhoto() {
        String theme = prefs.getString("selected_theme", "default");
        if (theme.startsWith("custom") || theme.startsWith("pic_")) {
            File bgFile = new File(getFilesDir(), theme + ".jpg");
            if (!bgFile.exists()) bgFile = new File(getFilesDir(), "custom_keyboard_bg.jpg");

            if (bgFile.exists() && bgFile.length() > 0 && bgImageView != null) {
            String bgKey = bgFile.getAbsolutePath() + ":" + bgFile.length() + ":" + bgFile.lastModified();
            if (bgKey.equals(lastBgPhotoKey) && bgImageView.getVisibility() == View.VISIBLE && bgImageView.getDrawable() != null) {
                return;
            }
                try {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(bgFile.getAbsolutePath(), bounds);
                    int sample = 1;
                    while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) {
                        sample *= 2;
                    }
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    Bitmap bmp = BitmapFactory.decodeFile(bgFile.getAbsolutePath(), opts);
                    if (bmp != null) {
                        bgImageView.setImageBitmap(bmp);
                    lastBgPhotoKey = bgKey;
                        bgImageView.setVisibility(View.VISIBLE);
                        if (rootLayout != null) rootLayout.setBackgroundColor(Color.TRANSPARENT);
                        applyErgonomicSuggestionBarStyle();
                        return;
                    }
                } catch (Exception ignored) {}
            }
        }
        lastBgPhotoKey = "";
        if (bgImageView != null) bgImageView.setVisibility(View.GONE);
        if (rootLayout != null) rootLayout.setBackgroundColor(colBg);
        applyErgonomicSuggestionBarStyle();
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (restarting && !TextUtils.isEmpty(lastTrackedInProgressWord)) {
            String pendingWord = lastTrackedInProgressWord;
            lastTrackedInProgressWord = "";
            rememberWord(pendingWord, false);
        } else {
            lastTrackedInProgressWord = "";
        }
        boolean hadSpecialUi = isEmoji || isQuickMenuOpen || isResizeMode || hasPressedIndicConsonant || isCapsLock;
        isEmoji = false;
        isQuickMenuOpen = false;
        isResizeMode = false;
        hasPressedIndicConsonant = false;
        isHoldingBackspace = false;
        activeRolloverCommit = null;
        activePressedKeyView = null;
        deleteLoopHandler.removeCallbacksAndMessages(null);
        dismissPopupPreview();
        dismissQuickEmojiPopup();
        dismissLangPopup();
        boolean hasRenderedKeys = (keyboardLayout != null && keyboardLayout.getChildCount() > 0);
        if (!restarting || !hasRenderedKeys) {
            reloadConfig();
            applyBackgroundPhoto();
        }
        manualCapsOverride = false;
        isCapsLock = false;
        previousFinishedWord = "";
        prevPrevFinishedWord = "";
        lastAutoLearnedWord = "";
        boolean capsChanged = evaluateAutoCaps();
        updateSuggestions();
        if (!restarting || !hasRenderedKeys || hadSpecialUi || capsChanged) {
            renderKeyboard();
        }
    }

    private boolean evaluateAutoCaps() {
        if (!autoCapsEnabled || manualCapsOverride || isEmoji || isCapsLock) return false;
        boolean prevCaps = isCaps;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) { isCaps = true; return prevCaps != isCaps; }

        CharSequence before = ic.getTextBeforeCursor(8, 0);
        if (before == null || before.length() == 0) {
            isCaps = true;
        } else {
            String str = before.toString();
            if (str.endsWith(". ") || str.endsWith("? ") || str.endsWith("! ") || str.endsWith("\n")) {
                isCaps = true;
            } else {
                String trimmed = str.trim();
                isCaps = (trimmed.isEmpty() || trimmed.endsWith(".") || trimmed.endsWith("?") || trimmed.endsWith("!"));
            }
        }
        return prevCaps != isCaps;
    }

    private boolean isIndicLanguage() {
        return "hi".equals(currentLanguage) || "mr".equals(currentLanguage) || "sa".equals(currentLanguage) || "ne".equals(currentLanguage);
    }

    private String[][] getResolvedLanguageRows() {
        switch (currentLanguage) {
            case "mr": case "hi": case "sa": case "ne":
                return new String[][]{DEVA_R1, DEVA_R2, DEVA_R3};
            case "gu":
                return new String[][]{
                    {"ક","ખ","ગ","ઘ","ચ","છ","જ","ઝ","ટ","ઠ"},
                    {"ત","થ","દ","ધ","ન","પ","ફ","બ","ભ","મ"},
                    {"ય","ર","લ","વ","શ","ષ","સ","હ","ળ","ક્ષ"}
                };
            case "pa":
                return new String[][]{
                    {"ਕ","ਖ","ਗ","ਘ","ਚ","ਛ","ਜ","ਝ","ਟ","ਠ"},
                    {"ਤ","ਥ","ਦ","ਧ","ਨ","ਪ","ਫ","ਬ","ਭ","ਮ"},
                    {"ਯ","ਰ","ਲ","ਵ","ਸ","ਹ","ੜ","ਸ਼","ਖ਼","ਗ਼"}
                };
            case "bn": case "as":
                return new String[][]{BENGALI_R1, BENGALI_R2, BENGALI_R3};
            case "or":
                return new String[][]{
                    {"କ","ଖ","ଗ","ଘ","ଚ","ଛ","ଜ","ଝ","ଟ","ଠ"},
                    {"ତ","ଥ","ଦ","ଧ","ନ","ପ","ଫ","ବ","ଭ","ମ"},
                    {"ଯ","ର","ଲ","ଵ","ଶ","ଷ","ସ","ହ","ଳ","କ୍ଷ"}
                };
            case "ta":
                return new String[][]{TAMIL_R1, TAMIL_R2, TAMIL_R3};
            case "te":
                return new String[][]{TELUGU_R1, TELUGU_R2, TELUGU_R3};
            case "kn":
                return new String[][]{
                    {"ಕ","ಖ","ಗ","ಘ","ಚ","ಛ","ಜ","ಝ","ಟ","ಠ"},
                    {"ತ","ಥ","ದ","ಧ","ನ","ಪ","ಫ","ಬ","ಭ","ಮ"},
                    {"ಯ","ರ","ಲ","ವ","ಶ","ಷ","ಸ","ಹ","ಳ","ಕ್ಷ"}
                };
            case "ml":
                return new String[][]{
                    {"ക","ഖ","ഗ","ഘ","ച","ഛ","ജ","ഝ","ട","ഠ"},
                    {"ത","ഥ","ദ","ധ","ന","പ","ഫ","ബ","ഭ","മ"},
                    {"യ","ര","ല","വ","ശ","ഷ","സ","ഹ","ള","ഴ"}
                };
            case "ar":
                return new String[][]{ARABIC_R1, ARABIC_R2, ARABIC_R3};
            case "ur":
                return new String[][]{
                    {"ق","و","ع","ر","ت","ے","ء","ی","ہ","پ"},
                    {"ا","س","د","ف","گ","ح","ج","ک","ل"},
                    {"ز","ش","چ","ط","ب","ن","م","ں","ڑ","ٹ"}
                };
            case "fa":
                return new String[][]{
                    {"ض","ص","ث","ق","ف","غ","ع","ه","خ","ح","ج","چ"},
                    {"ش","س","ی","ب","ل","ا","ت","ن","م","ک","گ"},
                    {"ظ","ط","ز","ژ","ر","ذ","د","پ","و"}
                };
            case "he":
                return new String[][]{
                    {"ק","ר","א","ט","ו","ן","ם","פ"},
                    {"ש","ד","ג","כ","ע","י","ח","ל","ך","ף"},
                    {"ז","ס","ב","ה","נ","מ","צ","ת","ץ"}
                };
            case "ru": case "be": case "kk":
                return new String[][]{CYRILLIC_R1, CYRILLIC_R2, CYRILLIC_R3};
            case "uk":
                return new String[][]{
                    {"Й","Ц","У","К","Е","Н","Г","Ш","Щ","З","Х","Ї"},
                    {"Ф","І","В","А","П","Р","О","Л","Д","Ж","Є"},
                    {"Я","Ч","С","М","И","Т","Ь","Б","Ю"}
                };
            case "bg": case "sr":
                return new String[][]{
                    {"Љ","Њ","Е","Р","Т","З","У","И","О","П","Ш"},
                    {"А","С","Д","Ф","Г","Х","Ј","К","Л","Ч","Ћ"},
                    {"Џ","Ц","В","Б","Н","М","Ђ","Ж"}
                };
            case "el":
                return new String[][]{
                    {"Ε","Ρ","Τ","Υ","Θ","Ι","Ο","Π"},
                    {"Α","Σ","Δ","Φ","Γ","Η","Ξ","Κ","Λ"},
                    {"Ζ","Χ","Ψ","Ω","Β","Ν","Μ"}
                };
            case "es":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P"},
                    {"A","S","D","F","G","H","J","K","L","Ñ"},
                    {"Z","X","C","V","B","N","M","Á","É"}
                };
            case "fr":
                return new String[][]{
                    {"A","Z","E","R","T","Y","U","I","O","P"},
                    {"Q","S","D","F","G","H","J","K","L","M"},
                    {"W","X","C","V","B","N","Ç","É","È"}
                };
            case "de": case "cs": case "sk": case "hu": case "hr":
                return new String[][]{
                    {"Q","W","E","R","T","Z","U","I","O","P","Ü"},
                    {"A","S","D","F","G","H","J","K","L","Ö","Ä"},
                    {"Y","X","C","V","B","N","M","ß"}
                };
            case "tr":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P","Ğ","Ü"},
                    {"A","S","D","F","G","H","J","K","L","Ş","İ"},
                    {"Z","X","C","V","B","N","M","Ö","Ç"}
                };
            case "sv": case "fi": case "no": case "da":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P","Å"},
                    {"A","S","D","F","G","H","J","K","L","Ö","Ä"},
                    {"Z","X","C","V","B","N","M","Ø","Æ"}
                };
            case "pl":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P","Ó"},
                    {"A","S","D","F","G","H","J","K","L","Ł","Ą"},
                    {"Z","X","C","V","B","N","M","Ę","Ż"}
                };
            case "ro":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P","Ă"},
                    {"A","S","D","F","G","H","J","K","L","Ş","Ţ"},
                    {"Z","X","C","V","B","N","M","Î","Â"}
                };
            case "ko":
                return new String[][]{
                    {"ㅂ","ㅈ","ㄷ","ㄱ","ㅅ","ㅛ","ㅕ","ㅑ","ㅐ","ㅔ"},
                    {"ㅁ","ㄴ","ㅇ","ㄹ","ㅎ","ㅗ","ㅓ","ㅏ","ㅣ"},
                    {"ㅋ","ㅌ","ㅊ","ㅍ","ㅠ","ㅜ","ㅡ"}
                };
            case "ja":
                if (isJaPage2) {
                    return new String[][]{
                        {"ま","み","む","め","も","や","ゆ","よ","ら","り"},
                        {"る","れ","ろ","わ","を","ん","ー","っ","ゃ","ゅ"},
                        {"ょ","ぁ","ぃ","ぅ","ぇ","ぉ","゛","゜","。","、"}
                    };
                }
                return new String[][]{
                    {"あ","い","う","え","お","か","き","く","け","こ"},
                    {"さ","し","す","せ","そ","た","ち","つ","て","と"},
                    {"な","に","ぬ","ね","の","は","ひ","ふ","へ","ほ"}
                };
            case "vi":
                return new String[][]{
                    {"ă","â","đ","ê","ô","ơ","ư","q","w","e","r"},
                    {"a","s","d","f","g","h","j","k","l","t","y"},
                    {"z","x","c","v","b","n","m","u","i","o","p"}
                };
            case "pt":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P"},
                    {"A","S","D","F","G","H","J","K","L","Ç"},
                    {"Z","X","C","V","B","N","M","Ã","Õ"}
                };
            case "it":
                return new String[][]{
                    {"Q","W","E","R","T","Y","U","I","O","P"},
                    {"A","S","D","F","G","H","J","K","L","Ò"},
                    {"Z","X","C","V","B","N","M","À","È"}
                };
            case "zh":
                return new String[][]{
                    {"ㄅ","ㄉ","ˇ","ˋ","ㄓ","ˊ","˙","ㄚ","ㄞ","ㄢ","ㄦ"},
                    {"ㄆ","ㄊ","ㄍ","ㄐ","ㄔ","ㄗ","ㄧ","ㄛ","ㄟ","ㄣ"},
                    {"ㄇ","ㄋ","ㄎ","ㄑ","ㄕ","ㄘ","ㄨ","ㄜ","ㄠ","ㄤ"}
                };
            case "th":
                return new String[][]{
                    {"ไ","ำ","พ","ะ","ั","ี","ร","น","ย","บ"},
                    {"ฟ","ห","ก","ด","เ","้","่","า","ส","ว"},
                    {"ผ","ป","แ","อ","ิ","ื","ท","ม","ใ","ฝ"}
                };
            default:
                return new String[][]{EN_R1, EN_R2, EN_R3};
        }
    }

    private int getBaseKeyboardHeight() {
        int rows = 4;
        if (showNumberRow && !isSymbols) rows++;
        if (isIndicLanguage() && !isSymbols) rows++;
        return (rows * (keyHeight + (keySpacingV * 2))) + 40;
    }

    private void showQuickEmojiPopup(View anchor) {
        dismissQuickEmojiPopup();
        try {
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setPadding(12, 10, 12, 10);
            strip.setGravity(Gravity.CENTER);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(colKeyNormal);
            bg.setCornerRadius(24);
            bg.setStroke(2, colActionKey);
            strip.setBackground(bg);

            int count = Math.min(6, recentEmojis.size());
            if (count == 0) {
                recentEmojis.add("😀");
                recentEmojis.add("❤️");
                recentEmojis.add("🔥");
                recentEmojis.add("👍");
                count = 4;
            }

            for (int i = 0; i < count; i++) {
                final String em = recentEmojis.get(i);
                TextView tv = new TextView(this);
                tv.setText(em);
                tv.setTextSize(22);
                tv.setPadding(14, 6, 14, 6);
                tv.setGravity(Gravity.CENTER);
                tv.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                        saveRecentEmoji(em);
                        commitRawText(em);
                        dismissQuickEmojiPopup();
                        renderKeyboard();
                    }
                });
                strip.addView(tv);
            }

            TextView tvClose = new TextView(this);
            tvClose.setText("✕");
            tvClose.setTextSize(14);
            tvClose.setTextColor(colKeyText);
            tvClose.setPadding(14, 6, 10, 6);
            tvClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissQuickEmojiPopup();
                }
            });
            strip.addView(tvClose);

            quickEmojiPopup = new PopupWindow(strip, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false);
            quickEmojiPopup.setOutsideTouchable(true);
            quickEmojiPopup.showAsDropDown(anchor, 0, -(anchor.getHeight() + 130));
        } catch (Exception ignored) {}
    }

    private void dismissQuickEmojiPopup() {
        try {
            if (quickEmojiPopup != null && quickEmojiPopup.isShowing()) {
                quickEmojiPopup.dismiss();
            }
        } catch (Exception ignored) {}
    }

    private void renderKeyboard() {
        if (keyboardLayout == null) return;
        dismissPopupPreview();
        activeRolloverCommit = null;
        activePressedKeyView = null;
        keyboardLayout.removeAllViews();

        DisplayMetrics dmLayout = getResources().getDisplayMetrics();
        int targetKbWidth = "off".equals(oneHandedMode) ? LinearLayout.LayoutParams.MATCH_PARENT : (int)(dmLayout.widthPixels * 0.82f);
        LinearLayout.LayoutParams kbLp = new LinearLayout.LayoutParams(targetKbWidth, LinearLayout.LayoutParams.WRAP_CONTENT);
        if ("left".equals(oneHandedMode)) kbLp.gravity = Gravity.START;
        else if ("right".equals(oneHandedMode)) kbLp.gravity = Gravity.END;
        else kbLp.gravity = Gravity.CENTER_HORIZONTAL;
        keyboardLayout.setLayoutParams(kbLp);

        renderQuickShortcutToolbar();
        if (suggestionRow != null) suggestionRow.setVisibility(isEmoji ? View.GONE : View.VISIBLE);

        if (isEmoji) {
            renderEmojiLayout();
            return;
        }

        if (showNumberRow && !isSymbols) {
            keyboardLayout.addView(buildNumberRow(NUMBER_ROW));
        }

        if (isIndicLanguage() && !isSymbols) {
            HorizontalScrollView matraScroll = new HorizontalScrollView(this);
            matraScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout matraRow = new LinearLayout(this);
            matraRow.setOrientation(LinearLayout.HORIZONTAL);
            matraRow.setPadding(4, keySpacingV, 4, keySpacingV);

            final boolean showMatras = hasPressedIndicConsonant && !TextUtils.isEmpty(lastIndicConsonant);
            String[] stripItems = showMatras ? INDIC_MATRAS : INDIC_VOWELS;

            for (final String m : stripItems) {
                final Button btnM = new Button(this);
                final String composed = showMatras ? (lastIndicConsonant + m) : m;
                btnM.setText(composed);
                btnM.setTextSize(13);
                btnM.setTextColor(colKeyText);
                btnM.setHapticFeedbackEnabled(true);
                if (activeFont != null) btnM.setTypeface(activeFont);

                GradientDrawable mBg = new GradientDrawable();
                mBg.setColor(colKeyNormal);
                mBg.setCornerRadii(getResolvedCornerRadii());
                if (showKeyBorders) mBg.setStroke(keyStrokeWidth, colStroke);
                btnM.setBackground(mBg);

                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(95, Math.max(70, keyHeight - 40));
                p.setMargins(keySpacingH / 2, 0, keySpacingH / 2, 0);
                btnM.setLayoutParams(p);

                btnM.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                        InputConnection ic = getCurrentInputConnection();
                        if (ic != null) {
                            if (showMatras) {
                                CharSequence before = ic.getTextBeforeCursor(lastIndicConsonant.length(), 0);
                                if (before != null && before.toString().equals(lastIndicConsonant)) {
                                    ic.deleteSurroundingText(lastIndicConsonant.length(), 0);
                                }
                            }
                            ic.commitText(composed, 1);
                        }
                        hasPressedIndicConsonant = false;
                        updateSuggestions();
                        renderKeyboard();
                    }
                });
                matraRow.addView(btnM);
            }
            matraScroll.addView(matraRow);
            keyboardLayout.addView(matraScroll);
        }

        String[][] langRows = getResolvedLanguageRows();
        String[] r1 = isSymbols ? (isSymbolsAlt ? SYM_ALT_1 : SYM_ROW_1) : langRows[0];
        String[] r2 = isSymbols ? (isSymbolsAlt ? SYM_ALT_2 : SYM_ROW_2) : langRows[1];
        String[] r3 = isSymbols ? (isSymbolsAlt ? SYM_ALT_3 : SYM_ROW_3) : langRows[2];

        String[] hintsR1 = isSymbols ? null : (showNumberRow ? HINTS_R1_SYMS : HINTS_R1_NUMS);

        keyboardLayout.addView(buildRow(r1, hintsR1));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        View leftSpacer = new View(this);
        leftSpacer.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 0.5f));
        row2.addView(leftSpacer);

        for (int i = 0; i < r2.length; i++) {
            row2.addView(createKeyWithHint(r2[i], (isSymbols || i >= HINTS_R2.length) ? null : HINTS_R2[i], 1.0f));
        }

        View rightSpacer = new View(this);
        rightSpacer.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 0.5f));
        row2.addView(rightSpacer);
        keyboardLayout.addView(row2);

        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (!isSymbols) {
            if ("ja".equals(currentLanguage)) {
                final Button btnJaPage = createActionButton(isJaPage2 ? "2/2" : "1/2", 1.4f, colActionKey, colActionText);
                btnJaPage.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                        isJaPage2 = !isJaPage2;
                        renderKeyboard();
                    }
                });
                row3.addView(btnJaPage);
            } else {
                row3.addView(createShiftKey());
            }
        } else {
            final Button btnMoreSym = createActionButton(isSymbolsAlt ? "1/2" : "=/<", 1.4f, colActionKey, colActionText);
            btnMoreSym.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    isSymbolsAlt = !isSymbolsAlt;
                    renderKeyboard();
                }
            });
            row3.addView(btnMoreSym);
        }

        for (int i = 0; i < r3.length; i++) {
            row3.addView(createKeyWithHint(r3[i], (isSymbols || i >= HINTS_R3.length) ? null : HINTS_R3[i], 1.0f));
        }

        row3.addView(createBackspaceKey());
        keyboardLayout.addView(row3);

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final Button btnMode = createActionButton(isSymbols ? "ABC" : "?123", 1.45f, colKeyNormal, colKeyText);
        btnMode.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent event) {
                int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN && !isSymbols) {
                    isModeHoldCtrl = true;
                    modeHoldUsedForShortcut = false;
                } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                    isModeHoldCtrl = false;
                }
                return false;
            }
        });
        btnMode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                if (modeHoldUsedForShortcut) { modeHoldUsedForShortcut = false; return; }
                isSymbols = !isSymbols;
                isSymbolsAlt = false;
                hasPressedIndicConsonant = false;
                renderKeyboard();
            }
        });
        bottomRow.addView(btnMode);

        float spaceWeight = 4.0f;
        if (showCommaButton) {
            final Button btnComma = createActionButton(",", 0.9f, colKeyNormal, colKeyText);
            btnComma.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                    hasPressedIndicConsonant = false;
                    commitRawText(transformTextForSelectedFont(",") + " ");
                    updateSuggestions();
                }
            });
            bottomRow.addView(btnComma);
        } else {
            spaceWeight += 0.9f;
        }

        if (showEmojiButton) {
            final Button btnEmoji = createActionButton(activeDisplayEmoji, 1.0f, colKeyNormal, colKeyText);
            btnEmoji.setTextSize(Math.max(14, Math.min(26, emojiFontSize - 4)));
            btnEmoji.setTypeface(Typeface.DEFAULT);

            final Handler emojiHoldHandler = new Handler(Looper.getMainLooper());
            final boolean[] emojiLongPressed = new boolean[]{false};
            final boolean[] emojiTouchCancelled = new boolean[]{false};
            final Runnable emojiLongPressRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!emojiTouchCancelled[0]) {
                        emojiLongPressed[0] = true;
                        vibrateHardware(35, btnEmoji);
                        showQuickEmojiPopup(btnEmoji);
                    }
                }
            };

            btnEmoji.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            emojiLongPressed[0] = false;
                            emojiTouchCancelled[0] = false;
                            emojiHoldHandler.removeCallbacksAndMessages(null);
                            emojiHoldHandler.postDelayed(emojiLongPressRunnable, 420);
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            if (event.getX() < 0 || event.getX() > v.getWidth() || event.getY() < 0 || event.getY() > v.getHeight()) {
                                emojiTouchCancelled[0] = true;
                                emojiHoldHandler.removeCallbacksAndMessages(null);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                            emojiHoldHandler.removeCallbacksAndMessages(null);
                            if (!emojiLongPressed[0] && !emojiTouchCancelled[0]) {
                                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                                dismissQuickEmojiPopup();
                                isEmoji = true;
                                renderKeyboard();
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                        case MotionEvent.ACTION_OUTSIDE:
                            emojiTouchCancelled[0] = true;
                            emojiHoldHandler.removeCallbacksAndMessages(null);
                            return true;
                    }
                    return false;
                }
            });
            bottomRow.addView(btnEmoji);
        } else {
            spaceWeight += 1.0f;
        }

        final Button btnSpace = createActionButton(currentLanguage.toUpperCase(), spaceWeight, colKeyNormal, Color.parseColor("#888888"));
        btnSpace.setGravity(Gravity.CENTER);
        btnSpace.setPadding(0, 0, 0, 0);
        btnSpace.setIncludeFontPadding(false);
        btnSpace.setMinHeight(0);
        btnSpace.setMinimumHeight(0);
        btnSpace.setMinWidth(0);
        btnSpace.setMinimumWidth(0);
        btnSpace.setTextSize(10);
        btnSpace.setGravity(Gravity.CENTER);
        btnSpace.setPadding(0, 0, 0, 0);
        btnSpace.setIncludeFontPadding(false);

        final Handler langSwitchHandler = new Handler(Looper.getMainLooper());
        final boolean[] spaceActionHandled = new boolean[]{false};
        final boolean[] spaceTouchCancelled = new boolean[]{false};
        final float[] spaceLastX = new float[]{0f};
        final Runnable spaceLongPressRunnable = new Runnable() {
            @Override
            public void run() {
                if (!spaceTouchCancelled[0]) {
                    spaceActionHandled[0] = true;
                    cycleToNextLanguage(btnSpace);
                }
            }
        };

        btnSpace.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        flushPendingRolloverKey();
                        spaceActionHandled[0] = false;
                        spaceTouchCancelled[0] = false;
                        spaceLastX[0] = event.getX();
                        langSwitchHandler.removeCallbacksAndMessages(null);
                        langSwitchHandler.postDelayed(spaceLongPressRunnable, 750);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - spaceLastX[0];
                        if (Math.abs(dx) > 28f) {
                            spaceActionHandled[0] = true;
                            langSwitchHandler.removeCallbacksAndMessages(null);
                            InputConnection ic = getCurrentInputConnection();
                            if (ic != null) {
                                int keyCode = (dx > 0) ? android.view.KeyEvent.KEYCODE_DPAD_RIGHT : android.view.KeyEvent.KEYCODE_DPAD_LEFT;
                                ic.sendKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode));
                                ic.sendKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode));
                            }
                            vibrateHardware(15, v);
                            spaceLastX[0] = event.getX();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        langSwitchHandler.removeCallbacksAndMessages(null);
                        if (!spaceActionHandled[0] && !spaceTouchCancelled[0]) {
                            playKeyFeedback(AudioManager.FX_KEYPRESS_SPACEBAR, v);
                            hasPressedIndicConsonant = false;
                            learnCompletedWordBeforeCursor();
                            commitRawText(" ");
                            boolean capsChanged = evaluateAutoCaps();
                            updateSuggestions();
                            if (capsChanged || isIndicLanguage()) renderKeyboard();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_OUTSIDE:
                        spaceTouchCancelled[0] = true;
                        langSwitchHandler.removeCallbacksAndMessages(null);
                        return true;
                }
                return false;
            }
        });
        bottomRow.addView(btnSpace);

        final Button btnDot = createActionButton(".", 0.9f, colKeyNormal, colKeyText);
        btnDot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flushPendingRolloverKey();
                playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                hasPressedIndicConsonant = false;
                learnCompletedWordBeforeCursor();
                commitRawText(transformTextForSelectedFont(".") + " ");
                boolean capsChanged = evaluateAutoCaps();
                updateSuggestions();
                if (capsChanged || isIndicLanguage()) renderKeyboard();
            }
        });

        final Button btnEnter = createActionButton("↵", 1.45f, colActionKey, colActionText);
        btnEnter.setTextSize(18);
        btnEnter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flushPendingRolloverKey();
                playKeyFeedback(AudioManager.FX_KEYPRESS_RETURN, v);
                hasPressedIndicConsonant = false;
                learnCompletedWordBeforeCursor();
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) {
                    ic.sendKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));
                    ic.sendKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER));
                }
                boolean capsChanged = evaluateAutoCaps();
                updateSuggestions();
                if (capsChanged || isIndicLanguage()) renderKeyboard();
            }
        });

        bottomRow.addView(btnDot);
        bottomRow.addView(btnEnter);
        keyboardLayout.addView(bottomRow);
    }

    private void flushPendingRolloverKey() {
        if (activeRolloverCommit != null) {
            Runnable toRun = activeRolloverCommit;
            activeRolloverCommit = null;
            if (activePressedKeyView != null) {
                activePressedKeyView.setAlpha(1.0f);
                activePressedKeyView = null;
            }
            toRun.run();
        }
    }

    private View createShiftKey() {
        final FrameLayout shiftContainer = new FrameLayout(this);
        shiftContainer.setHapticFeedbackEnabled(true);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(getResolvedCornerRadii());

        int shiftBg = colShiftKey;
        shape.setColor(shiftBg);
        if (showKeyBorders) shape.setStroke(keyStrokeWidth, colStroke);
        shiftContainer.setBackground(shape);

        LinearLayout.LayoutParams shiftParams = new LinearLayout.LayoutParams(0, keyHeight, 1.5f);
        shiftParams.setMargins(keySpacingH / 2, keySpacingV / 2, keySpacingH / 2, keySpacingV / 2);
        shiftContainer.setLayoutParams(shiftParams);

        LinearLayout shiftIconLayout = new LinearLayout(this);
        shiftIconLayout.setOrientation(LinearLayout.VERTICAL);
        shiftIconLayout.setGravity(Gravity.CENTER);

        TextView tvShift = new TextView(this);
        tvShift.setText(isCaps ? "▲" : "△");
        tvShift.setTextSize(keyFontSize - 1);
        tvShift.setTextColor(colShiftText);
        tvShift.setTypeface(Typeface.DEFAULT_BOLD);
        tvShift.setGravity(Gravity.CENTER);
        shiftIconLayout.addView(tvShift);

        if (isCapsLock) {
            View underline = new View(this);
            underline.setBackgroundColor(colShiftText);
            LinearLayout.LayoutParams ulParams = new LinearLayout.LayoutParams(24, 4);
            ulParams.gravity = Gravity.CENTER_HORIZONTAL;
            ulParams.setMargins(0, 2, 0, 0);
            shiftIconLayout.addView(underline, ulParams);
        }

        FrameLayout.LayoutParams containerLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        containerLp.gravity = Gravity.CENTER;
        shiftContainer.addView(shiftIconLayout, containerLp);

        final Handler capsHoldHandler = new Handler(Looper.getMainLooper());
        final boolean[] isLongPressLocked = new boolean[]{false};
        final boolean[] shiftTouchCancelled = new boolean[]{false};
        final Runnable capsLockRunnable = new Runnable() {
            @Override
            public void run() {
                if (!shiftTouchCancelled[0]) {
                    isLongPressLocked[0] = true;
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, shiftContainer);
                    isCapsLock = true;
                    isCaps = true;
                    manualCapsOverride = true;
                    renderKeyboard();
                }
            }
        };

        shiftContainer.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        flushPendingRolloverKey();
                        isLongPressLocked[0] = false;
                        shiftTouchCancelled[0] = false;
                        capsHoldHandler.removeCallbacksAndMessages(null);
                        capsHoldHandler.postDelayed(capsLockRunnable, 600);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (event.getX() < 0 || event.getX() > v.getWidth() || event.getY() < 0 || event.getY() > v.getHeight()) {
                            shiftTouchCancelled[0] = true;
                            capsHoldHandler.removeCallbacksAndMessages(null);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        capsHoldHandler.removeCallbacksAndMessages(null);
                        if (!isLongPressLocked[0] && !shiftTouchCancelled[0]) {
                            playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                            if (isCapsLock) {
                                isCapsLock = false;
                                isCaps = false;
                                manualCapsOverride = false;
                            } else {
                                manualCapsOverride = true;
                                isCaps = !isCaps;
                            }
                            renderKeyboard();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_OUTSIDE:
                        shiftTouchCancelled[0] = true;
                        capsHoldHandler.removeCallbacksAndMessages(null);
                        return true;
                }
                return false;
            }
        });
        return shiftContainer;
    }

    private View createBackspaceKey() {
        final Button btnDel = createActionButton("⌫", 1.5f, colDeleteKey, colDeleteText);
        final float[] bsDownX = new float[]{0f};
        final boolean[] bsSwiped = new boolean[]{false};
        btnDel.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        flushPendingRolloverKey();
                        isHoldingBackspace = true;
                        bsSwiped[0] = false;
                        bsDownX[0] = event.getX();
                        backspaceStartTime = System.currentTimeMillis();
                        playKeyFeedback(AudioManager.FX_KEYPRESS_DELETE, v);
                        deleteSingleChar();
                        deleteLoopHandler.removeCallbacksAndMessages(null);
                        deleteLoopHandler.postDelayed(deleteLoopRunnable, 300);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!bsSwiped[0] && (bsDownX[0] - event.getX()) > 45f) {
                            bsSwiped[0] = true;
                            isHoldingBackspace = false;
                            deleteLoopHandler.removeCallbacksAndMessages(null);
                            deleteWholeWordAtOnce();
                            vibrateHardware(30, v);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_OUTSIDE:
                        isHoldingBackspace = false;
                        deleteLoopHandler.removeCallbacksAndMessages(null);
                        return true;
                }
                return false;
            }
        });
        return btnDel;
    }

    private void renderQuickShortcutToolbar() {
        if (quickToolbarRow == null || resizeControlRow == null) return;
        quickToolbarRow.removeAllViews();
        resizeControlRow.removeAllViews();
        if ((!isQuickMenuOpen && !isResizeMode) || isEmoji) {
            quickToolbarRow.setVisibility(View.GONE);
            resizeControlRow.setVisibility(View.GONE);
            return;
        }
        loadImeUiStrings();
        if (!isResizeMode) {
            quickToolbarRow.setVisibility(View.VISIBLE);

        String ohLabel = "off".equals(oneHandedMode) ? trIme("qm_1hand", "1-Hand") : ("left".equals(oneHandedMode) ? trIme("qm_flipr", "Flip R") : trIme("qm_full", "Full"));

        Button btnOpenApp = createToolbarChip("⚙ " + trIme("qm_app", "App"), colKeyNormal, colKeyText);
        btnOpenApp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                try {
                    android.content.Intent intent = new android.content.Intent(NothingIME.this, MainActivity.class);
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(intent);
                } catch (Exception ignored) {}
            }
        });

        Button btnOneHand = createToolbarChip(ohLabel, !"off".equals(oneHandedMode) ? colActionKey : colKeyNormal, !"off".equals(oneHandedMode) ? colActionText : colKeyText);
        btnOneHand.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                String next = "off".equals(oneHandedMode) ? "left" : ("left".equals(oneHandedMode) ? "right" : "off");
                oneHandedMode = next;
                prefs.edit().putString("one_handed_mode", next).apply();
                renderKeyboard();
            }
        });

        Button btnResize = createToolbarChip(isResizeMode ? "✓ " + trIme("qm_done", "Done") : "↕ " + trIme("qm_size", "Size"), isResizeMode ? colActionKey : colKeyNormal, isResizeMode ? colActionText : colKeyText);
        btnResize.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                isResizeMode = !isResizeMode;
                renderKeyboard();
            }
        });

        quickToolbarRow.addView(btnOpenApp);
        quickToolbarRow.addView(btnOneHand);
        quickToolbarRow.addView(btnResize);
        Button btnPcMode = createToolbarChip(isPcMode ? "PC ON" : "PC", isPcMode ? colActionKey : colKeyNormal, isPcMode ? colActionText : colKeyText);
        btnPcMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                isPcMode = !isPcMode;
                if (!isPcMode) { isCtrlActive = false; isAltActive = false; }
                updatePcModeRow();
                renderKeyboard();
            }
        });
        quickToolbarRow.addView(btnPcMode);
        } else {
            quickToolbarRow.setVisibility(View.GONE);
        }

        if (isResizeMode) {
            resizeControlRow.setVisibility(View.VISIBLE);
            Button btnSmaller = createToolbarChip("\u2212", colKeyNormal, colKeyText);
            btnSmaller.setTextSize(16);
            btnSmaller.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    keyHeight = Math.max(MIN_KEY_HEIGHT, keyHeight - 5);
                    prefs.edit().putInt("key_height", keyHeight).apply();
                    renderKeyboard();
                }
            });

            TextView tvSizeInfo = new TextView(this);
            tvSizeInfo.setText(keyHeight + "px");
            tvSizeInfo.setTextColor(colKeyText);
            tvSizeInfo.setTextSize(12);
            if (activeFont != null) tvSizeInfo.setTypeface(activeFont);
            tvSizeInfo.setGravity(Gravity.CENTER);
            tvSizeInfo.setPadding(10, 0, 10, 0);

            Button btnLarger = createToolbarChip("+", colKeyNormal, colKeyText);
            btnLarger.setTextSize(16);
            btnLarger.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    keyHeight = Math.min(MAX_KEY_HEIGHT, keyHeight + 5);
                    prefs.edit().putInt("key_height", keyHeight).apply();
                    renderKeyboard();
                }
            });

            Button btnReset = createToolbarChip(trIme("qm_reset", "Reset"), colKeyNormal, colActionKey);
            btnReset.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    keyHeight = 140;
                    prefs.edit().putInt("key_height", 140).apply();
                    renderKeyboard();
                }
            });

            Button btnDone = createToolbarChip("\u2713", colActionKey, colActionText);
            btnDone.setTextSize(15);
            btnDone.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    isResizeMode = false;
                    isQuickMenuOpen = false;
                    renderKeyboard();
                    updateSuggestions();
                }
            });

            resizeControlRow.addView(btnSmaller);
            resizeControlRow.addView(tvSizeInfo);
            resizeControlRow.addView(btnLarger);
            resizeControlRow.addView(btnReset);
            resizeControlRow.addView(btnDone);
        } else {
            resizeControlRow.setVisibility(View.GONE);
        }
    }

    private Button createToolbarChip(String label, int bgColor, int txtColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setTextColor(txtColor);
        if (activeFont != null) b.setTypeface(activeFont);
        b.setPadding(16, 4, 16, 4);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadii(getResolvedCornerRadii());
        gd.setColor(bgColor);
        if (showKeyBorders) gd.setStroke(keyStrokeWidth, colStroke);
        b.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 66, 1.0f);
        lp.setMargins(4, 2, 4, 2);
        b.setLayoutParams(lp);
        return b;
    }

    private void renderEmojiLayout() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int oneCmPx = (int) ((dm.ydpi / 2.54f) * 1.0f);
        final int targetTotalHeight = getBaseKeyboardHeight() + oneCmPx;
        final int bottomBarHeight = 110;

        final LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(4, 4, 4, 4);

        Button btnAbc = createActionButton("ABC", 1.4f, colActionKey, colActionText);
        btnAbc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { isEmoji = false; renderKeyboard(); }
        });

        Button btnSpace = createActionButton("· · ·", 4.5f, colKeyNormal, Color.parseColor("#888888"));
        btnSpace.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { commitRawText(" "); }
        });

        bottomBar.addView(btnAbc);
        bottomBar.addView(btnSpace);
        bottomBar.addView(createBackspaceKey());

        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setPadding(4, 4, 4, 8);

        String[] tags = {"All", "Recents", "Smileys", "Hands", "Hearts", "Animals", "Food", "Objects"};
        for (final String t : tags) {
            Button tagBtn = new Button(this);
            tagBtn.setText(t.equals("All") ? "🔍 All" : t);
            tagBtn.setTextSize(11);
            tagBtn.setTextColor(Color.WHITE);
            GradientDrawable tBg = new GradientDrawable();
            tBg.setCornerRadii(getResolvedCornerRadii());
            tBg.setColor(activeSearchTag.equals(t) ? colActionKey : Color.parseColor("#222226"));
            tagBtn.setBackground(tBg);

            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 75);
            p.setMargins(4, 0, 4, 0);
            tagBtn.setLayoutParams(p);
            tagBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeSearchTag = t;
                    renderKeyboard();
                }
            });
            catRow.addView(tagBtn);
        }
        catScroll.addView(catRow);
        keyboardLayout.addView(catScroll);

        emojiScrollView = new ScrollView(this);
        emojiScrollView.setVerticalScrollBarEnabled(true);

        LinearLayout emojiContainer = new LinearLayout(this);
        emojiContainer.setOrientation(LinearLayout.VERTICAL);

        if (!recentEmojis.isEmpty()) {
            addEmojiSection(emojiContainer, "Recently Used", recentEmojis.toArray(new String[0]));
        }

        if ("All".equals(activeSearchTag) || "Smileys".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Smileys & Emotions", EMOJI_SMILEYS);
        }
        if ("All".equals(activeSearchTag) || "Hands".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Hands & Gestures", EMOJI_GESTURES);
        }
        if ("All".equals(activeSearchTag) || "Hearts".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Hearts & Symbols", EMOJI_HEARTS);
        }
        if ("All".equals(activeSearchTag) || "Animals".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Animals & Nature", EMOJI_ANIMALS);
        }
        if ("All".equals(activeSearchTag) || "Food".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Food & Drink", EMOJI_FOOD);
        }
        if ("All".equals(activeSearchTag) || "Objects".equals(activeSearchTag)) {
            addEmojiSection(emojiContainer, "Objects & Tech", EMOJI_OBJECTS);
        }

        emojiScrollView.addView(emojiContainer);

        final LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, targetTotalHeight - bottomBarHeight);
        keyboardLayout.addView(emojiScrollView, scrollParams);
        keyboardLayout.addView(bottomBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, bottomBarHeight));
    }

    private void addEmojiSection(LinearLayout container, String title, String[] dataset) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(Color.GRAY);
        tv.setTextSize(12);
        tv.setPadding(16, 14, 16, 4);
        container.addView(tv);

        int cols = 8;
        LinearLayout row = null;
        for (int i = 0; i < dataset.length; i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                container.addView(row);
            }
            final String em = dataset[i];
            final Button btn = new Button(this);
            btn.setText(em);
            btn.setTextSize(emojiFontSize);
            btn.setBackgroundColor(Color.TRANSPARENT);
            btn.setHapticFeedbackEnabled(true);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                    saveRecentEmoji(em);
                    commitRawText(em);
                }
            });
            if (row != null) row.addView(btn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        }
    }

    private LinearLayout buildNumberRow(String[] numbers) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        for (final String num : numbers) row.addView(createKeyWithHint(num, null, 1.0f));
        return row;
    }

    private LinearLayout buildRow(String[] keys, String[] hints) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < keys.length; i++) {
            row.addView(createKeyWithHint(keys[i], (hints != null && i < hints.length) ? hints[i] : null, 1.0f));
        }
        return row;
    }

    private boolean isUnicodeGlyphFont() {
        return "simple".equals(fontStyle) || "casual".equals(fontStyle) ||
               "circled_dot".equals(fontStyle) || "braille".equals(fontStyle) ||
               "gothic".equals(fontStyle) || "double_struck".equals(fontStyle) ||
               "bold_italic".equals(fontStyle) || "fullwidth".equals(fontStyle) ||
               "small_caps".equals(fontStyle) || "squared".equals(fontStyle);
    }

    private String resolveDisplayGlyph(String raw) {
        String base = (isCaps || isSymbols) ? raw.toUpperCase() : raw.toLowerCase();
        if (!isSymbols && base.length() == 1 && isUnicodeGlyphFont()) {
            return mapCharToUnicodeFont(base.charAt(0), fontStyle);
        }
        return base;
    }

    private String resolveHintGlyph(String hint) {
        if (hint != null && hint.length() == 1 && isUnicodeGlyphFont()) {
            return mapCharToUnicodeFont(hint.charAt(0), fontStyle);
        }
        return hint;
    }
    private View createKeyWithHint(final String rawLetter, final String hintText, float weight) {
        final FrameLayout container = new FrameLayout(this);
        container.setHapticFeedbackEnabled(true);

        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(getResolvedCornerRadii());
        shape.setColor(colKeyNormal);
        if (showKeyBorders) shape.setStroke(keyStrokeWidth, colStroke);
        container.setBackground(shape);

        final String displayText = resolveDisplayGlyph(rawLetter);

        final TextView tvMain = new TextView(this);
        tvMain.setText(displayText);
        tvMain.setTextSize(keyFontSize);
        tvMain.setTextColor(colKeyText);
        if (activeFont != null) {
            tvMain.setTypeface(activeFont);
        }
        if ("dot".equals(fontStyle) && Build.VERSION.SDK_INT >= 21) {
            tvMain.setLetterSpacing(0.08f);
        }

        FrameLayout.LayoutParams mainParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        mainParams.gravity = Gravity.CENTER;
        container.addView(tvMain, mainParams);

        if (hintText != null && !isSymbols) {
            TextView tvHint = new TextView(this);
            tvHint.setText(resolveHintGlyph(hintText));
            tvHint.setTextSize(hintFontSize);
            tvHint.setTextColor(colHintText);
            if (activeFont != null) tvHint.setTypeface(activeFont);
            FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            hintParams.gravity = Gravity.TOP | Gravity.END;
            hintParams.setMargins(0, 3, 6, 0);
            container.addView(tvHint, hintParams);
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, keyHeight, weight);
        params.setMargins(keySpacingH / 2, keySpacingV / 2, keySpacingH / 2, keySpacingV / 2);
        container.setLayoutParams(params);

        final Handler longPressHandler = new Handler(Looper.getMainLooper());
        final boolean[] isLongPressed = new boolean[]{false};
        final boolean[] keyTouchCancelled = new boolean[]{false};
        final boolean[] keyCommitted = new boolean[]{false};
        final int[] trackedPointerId = new int[]{-1};

        final Runnable commitThisKey = new Runnable() {
            @Override
            public void run() {
                if (keyCommitted[0] || isLongPressed[0] || keyTouchCancelled[0]) return;
                keyCommitted[0] = true;
                longPressHandler.removeCallbacksAndMessages(null);
                if (isIndicLanguage() && !isSymbols && !Character.isDigit(rawLetter.charAt(0))) {
                    lastIndicConsonant = rawLetter;
                    hasPressedIndicConsonant = true;
                } else {
                    hasPressedIndicConsonant = false;
                }
                appendChar(rawLetter);
            }
        };

        final Runnable longPressRunnable = new Runnable() {
            @Override
            public void run() {
                if (!keyTouchCancelled[0] && !keyCommitted[0] && hintText != null && !isSymbols) {
                    isLongPressed[0] = true;
                    keyCommitted[0] = true;
                    if (activeRolloverCommit == commitThisKey) {
                        activeRolloverCommit = null;
                        activePressedKeyView = null;
                    }
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, container);
                    container.setAlpha(1.0f);
                    dismissPopupPreview();
                    hasPressedIndicConsonant = false;
                    commitRawText(transformTextForSelectedFont(hintText));
                    boolean capsChanged = evaluateAutoCaps();
                    updateSuggestions();
                    if (capsChanged || isIndicLanguage()) renderKeyboard();
                }
            }
        };

        container.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        flushPendingRolloverKey();
                        int downIdx = event.getActionIndex();
                        trackedPointerId[0] = event.getPointerId(downIdx);
                        isLongPressed[0] = false;
                        keyTouchCancelled[0] = false;
                        keyCommitted[0] = false;
                        activeRolloverCommit = commitThisKey;
                        activePressedKeyView = container;

                        container.setAlpha(0.65f);
                        playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                        if (showKeyPopup) showPopupPreview(container, displayText);

                        longPressHandler.removeCallbacksAndMessages(null);
                        longPressHandler.postDelayed(longPressRunnable, longPressDelay);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int moveIdx = event.findPointerIndex(trackedPointerId[0]);
                        if (moveIdx < 0) return true;
                        float mx = event.getX(moveIdx);
                        float my = event.getY(moveIdx);
                        float padX = Math.min(touchSlopPx * 0.45f, v.getWidth() * 0.15f);
                        if (mx < -padX || mx > v.getWidth() + padX || my < 0 || my > v.getHeight()) {
                            keyTouchCancelled[0] = true;
                            if (activeRolloverCommit == commitThisKey) {
                                activeRolloverCommit = null;
                                activePressedKeyView = null;
                            }
                            container.setAlpha(1.0f);
                            longPressHandler.removeCallbacksAndMessages(null);
                            dismissPopupPreview();
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_POINTER_UP:
                        int upIdx = event.getActionIndex();
                        if (event.getPointerId(upIdx) == trackedPointerId[0]) {
                            trackedPointerId[0] = -1;
                            container.setAlpha(1.0f);
                            longPressHandler.removeCallbacksAndMessages(null);
                            dismissPopupPreview();
                            if (activeRolloverCommit == commitThisKey) {
                                activeRolloverCommit = null;
                                activePressedKeyView = null;
                            }
                            commitThisKey.run();
                        }
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_OUTSIDE:
                        trackedPointerId[0] = -1;
                        keyTouchCancelled[0] = true;
                        if (activeRolloverCommit == commitThisKey) {
                            activeRolloverCommit = null;
                            activePressedKeyView = null;
                        }
                        container.setAlpha(1.0f);
                        longPressHandler.removeCallbacksAndMessages(null);
                        dismissPopupPreview();
                        return true;
                }
                return false;
            }
        });
        return container;
    }

    private Button createActionButton(String text, float weight, int bgColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(keyFontSize);
        btn.setHapticFeedbackEnabled(true);
        if (activeFont != null) btn.setTypeface(activeFont);
        btn.setTextColor(textColor);
        btn.setAllCaps(false);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(0, 0, 0, 0);

        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(getResolvedCornerRadii());
        shape.setColor(bgColor);
        if (showKeyBorders) shape.setStroke(keyStrokeWidth, colStroke);
        btn.setBackground(shape);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, keyHeight, weight);
        params.setMargins(keySpacingH / 2, keySpacingV / 2, keySpacingH / 2, keySpacingV / 2);
        btn.setLayoutParams(params);
        return btn;
    }

    private void showPopupPreview(View anchor, String text) {
        dismissPopupPreview();
        try {
            popupText.setText(text);
            popupText.setTextColor(colKeyText);
            int xOffset = (anchor.getWidth() - 115) / 2;
            int yOffset = -(anchor.getHeight() + 160);
            previewPopup.showAsDropDown(anchor, xOffset, yOffset);
            popupWatchdogHandler.removeCallbacks(popupWatchdogRunnable);
            popupWatchdogHandler.postDelayed(popupWatchdogRunnable, 700);
        } catch (Exception ignored) {}
    }

    private void dismissPopupPreview() {
        try {
            popupWatchdogHandler.removeCallbacks(popupWatchdogRunnable);
            if (previewPopup != null && previewPopup.isShowing()) previewPopup.dismiss();
        } catch (Exception ignored) {}
    }

    private void appendChar(String rawLetter) {
        String characterToCommit = isSymbols ? rawLetter : (isCaps ? rawLetter.toUpperCase() : rawLetter.toLowerCase());
        commitRawText(transformTextForSelectedFont(characterToCommit));
        boolean capsChanged = false;
        if (isCaps && !isCapsLock) {
            isCaps = false;
            capsChanged = true;
        }
        if (capsChanged || isIndicLanguage()) {
            renderKeyboard();
        }
        updateSuggestions();
    }

    private void deleteSingleChar() {
        hasPressedIndicConsonant = false;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        CharSequence textBefore = ic.getTextBeforeCursor(4, 0);
        if (textBefore != null && textBefore.length() > 0) {
            int len = textBefore.length();
            char lastChar = textBefore.charAt(len - 1);
            if (Character.isWhitespace(lastChar) && !TextUtils.isEmpty(lastAutoLearnedWord)) {
                removeLearnedWord(lastAutoLearnedWord);
                lastAutoLearnedWord = "";
            }
            if (Character.isLowSurrogate(lastChar) && len >= 2 && Character.isHighSurrogate(textBefore.charAt(len - 2))) {
                ic.deleteSurroundingText(2, 0);
            } else {
                ic.deleteSurroundingText(1, 0);
            }
        } else {
            ic.deleteSurroundingText(1, 0);
        }

        boolean capsChanged = evaluateAutoCaps();
        updateSuggestions();
        if (capsChanged || isIndicLanguage()) renderKeyboard();
    }

    private void deleteWholeWordAtOnce() {
        hasPressedIndicConsonant = false;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence textBefore = ic.getTextBeforeCursor(60, 0);
        if (textBefore == null || textBefore.length() == 0) return;

        String str = textBefore.toString();
        int len = str.length();
        int i = len - 1;
        while (i >= 0 && Character.isWhitespace(str.charAt(i))) i--;
        while (i >= 0 && !Character.isWhitespace(str.charAt(i))) i--;

        String deletedWord = str.substring(i + 1).trim();
        if (!TextUtils.isEmpty(deletedWord)) {
            removeLearnedWord(deletedWord);
        }

        int deleteLen = len - (i + 1);
        if (deleteLen > 0) ic.deleteSurroundingText(deleteLen, 0);
        else deleteSingleChar();
        boolean capsChanged = evaluateAutoCaps();
        updateSuggestions();
        if (capsChanged || isIndicLanguage()) renderKeyboard();
    }

    private void learnCompletedWordBeforeCursor() {
        if (isSensitiveField()) return;
        String word = extractWordDirectlyBeforeCursor();
        if (!word.isEmpty()) rememberWord(word, false);
        lastTrackedInProgressWord = "";
    }

    private String extractWordDirectlyBeforeCursor() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return "";
        CharSequence text = ic.getTextBeforeCursor(40, 0);
        if (text == null || text.length() == 0) return "";

        int len = text.length();
        if (Character.isWhitespace(text.charAt(len - 1))) return "";

        int i = len - 1;
        while (i >= 0 && !Character.isWhitespace(text.charAt(i))) i--;
        return text.subSequence(i + 1, len).toString();
    }

    private String[] extractLastTwoFinishedWords() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return new String[]{"", ""};
        CharSequence text = ic.getTextBeforeCursor(80, 0);
        if (text == null || text.length() == 0) return new String[]{"", ""};

        String trimmed = text.toString().trim();
        if (trimmed.isEmpty()) return new String[]{"", ""};

        String[] parts = trimmed.split("\\s+");
        if (parts.length == 1) return new String[]{"", parts[0].toLowerCase()};
        return new String[]{parts[parts.length - 2].toLowerCase(), parts[parts.length - 1].toLowerCase()};
    }

    private String applyTypedCase(String candidate, String typed) {
        if (candidate == null || candidate.isEmpty()) return candidate;
        if (typed != null && !typed.isEmpty()) {
            boolean hasLetter = false;
            boolean allUpper = true;
            for (int i = 0; i < typed.length(); i++) {
                char c = typed.charAt(i);
                if (Character.isLetter(c)) {
                    hasLetter = true;
                    if (!Character.isUpperCase(c)) { allUpper = false; break; }
                }
            }
            if (hasLetter && allUpper && (typed.length() > 1 || isCapsLock)) {
                return candidate.toUpperCase();
            }
            if (Character.isUpperCase(typed.charAt(0))) {
                return Character.toUpperCase(candidate.charAt(0)) + candidate.substring(1).toLowerCase();
            }
            return candidate.toLowerCase();
        }
        if (isCapsLock) return candidate.toUpperCase();
        if (isCaps) return Character.toUpperCase(candidate.charAt(0)) + candidate.substring(1).toLowerCase();
        return candidate.toLowerCase();
    }

    private void updateSuggestions() {
        if (suggestionRow == null) return;
        if (isSensitiveField()) {
            lastTrackedInProgressWord = "";
            suggestionRow.removeAllViews();
            return;
        }

        final String inProgressWord = extractWordDirectlyBeforeCursor();
        lastTrackedInProgressWord = inProgressWord;
        final String[] lastTwo = inProgressWord.isEmpty() ? extractLastTwoFinishedWords() : new String[]{"", ""};
        final int seq = suggestionSeq.incrementAndGet();

        suggestionExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<String> words = new ArrayList<>();
                String bestEmoji = null;

                if (!inProgressWord.isEmpty()) {
                    String prefix = inProgressWord.toLowerCase();

                    if (SMART_EMOJI_MAP.containsKey(prefix) && SMART_EMOJI_MAP.get(prefix).length > 0) {
                        bestEmoji = SMART_EMOJI_MAP.get(prefix)[0];
                    }

                    List<String> trieMatches = queryTriePrefix(prefix, 30);
                    for (String m : trieMatches) {
                        if (m.equalsIgnoreCase(prefix)) {
                            words.add(m);
                            break;
                        }
                    }
                    for (String m : trieMatches) {
                        boolean dup = false;
                        for (String existing : words) {
                            if (existing.equalsIgnoreCase(m)) { dup = true; break; }
                        }
                        if (!dup) words.add(m);
                        if (words.size() >= 3) break;
                    }

                    if (words.size() < 3 && smartTypoFix && prefix.length() >= 3) {
                        final List<String> fuzzyCandidates = new ArrayList<>();
                        final Map<String, Double> costMap = new HashMap<>();
                        for (String w : EN_BIG_DICTIONARY) {
                            if (!words.contains(w)) {
                                double cost = proximityEditCost(prefix, w);
                                if (cost <= 1.45) {
                                    fuzzyCandidates.add(w);
                                    costMap.put(w, cost);
                                }
                            }
                        }
                        Collections.sort(fuzzyCandidates, new Comparator<String>() {
                            @Override
                            public int compare(String a, String b) {
                                return Double.compare(costMap.get(a), costMap.get(b));
                            }
                        });
                        for (String fc : fuzzyCandidates) {
                            words.add(fc);
                            if (words.size() >= 3) break;
                        }
                    }

                    if (words.isEmpty()) words.add(inProgressWord);
                } else {
                    String prev2 = lastTwo[0];
                    String prev1 = lastTwo[1];

                    if (SMART_EMOJI_MAP.containsKey(prev1) && SMART_EMOJI_MAP.get(prev1).length > 0) {
                        bestEmoji = SMART_EMOJI_MAP.get(prev1)[0];
                    }

                    if (!TextUtils.isEmpty(prev2) && !TextUtils.isEmpty(prev1)) {
                        String triKey = prev2 + " " + prev1;
                        synchronized (dictLock) {
                            List<String> learnedTri = userLearnedTrigrams.get(triKey);
                            if (learnedTri != null) {
                                for (String w : learnedTri) {
                                    if (!words.contains(w)) words.add(w);
                                    if (words.size() >= 3) break;
                                }
                            }
                        }
                    if (words.size() < 3 && (currentLanguage != null && currentLanguage.startsWith("en")) && BASE_TRIGRAMS.containsKey(triKey)) {
                            for (String w : BASE_TRIGRAMS.get(triKey)) {
                                if (!words.contains(w)) words.add(w);
                                if (words.size() >= 3) break;
                            }
                        }
                    }

                    if (words.size() < 3 && !TextUtils.isEmpty(prev1)) {
                        synchronized (dictLock) {
                    for (String w : getLangNextWords(prev1, 3)) { if (!words.contains(w)) words.add(w); if (words.size() >= 3) break; }
                            List<String> learnedBi = userLearnedBigrams.get(prev1);
                            if (learnedBi != null) {
                                for (String w : learnedBi) {
                                    if (!words.contains(w)) words.add(w);
                                    if (words.size() >= 3) break;
                                }
                            }
                        }
                    if (words.size() < 3 && (currentLanguage != null && currentLanguage.startsWith("en")) && BASE_BIGRAMS.containsKey(prev1)) {
                            for (String w : BASE_BIGRAMS.get(prev1)) {
                                if (!words.contains(w)) words.add(w);
                                if (words.size() >= 3) break;
                            }
                        }
                    }

                    if (words.isEmpty()) {
                    // idle 3-word fallback removed
                    }
                }

                List<String> casedWords = new ArrayList<>();
                for (String cw : words) {
                    String formatted = applyTypedCase(cw, inProgressWord);
                    if (!casedWords.contains(formatted)) casedWords.add(formatted);
                    if (casedWords.size() >= 3) break;
                }
                words.clear();
                words.addAll(casedWords);
                final String resolvedEmoji = bestEmoji;
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != suggestionSeq.get() || suggestionRow == null) return;
                        suggestionRow.removeAllViews();
                        renderThreeSlotSuggestionBar(words, resolvedEmoji, inProgressWord);
                    }
                });
            }
        });
    }

    private CharSequence formatGhostSuggestion(String suggestion, String typedPrefix) {
        if (TextUtils.isEmpty(typedPrefix) || suggestion.length() <= typedPrefix.length()) {
            return suggestion;
        }
        if (suggestion.toLowerCase().startsWith(typedPrefix.toLowerCase())) {
            SpannableString ss = new SpannableString(suggestion);
            int ghostColor = Color.argb(135, Color.red(colKeyText), Color.green(colKeyText), Color.blue(colKeyText));
            ss.setSpan(new ForegroundColorSpan(ghostColor), typedPrefix.length(), suggestion.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return ss;
        }
        return suggestion;
    }

    private void addLeftShortcutToggleToSuggestionBar() {
        if (suggestionRow == null) return;
        TextView btnToggleMenu = new TextView(this);
        btnToggleMenu.setText(isQuickMenuOpen ? "✕" : "⋮");
        btnToggleMenu.setTextSize(16);
        btnToggleMenu.setTextColor(isQuickMenuOpen ? colActionText : colKeyText);
        if (activeFont != null) btnToggleMenu.setTypeface(activeFont, Typeface.BOLD);
        btnToggleMenu.setGravity(Gravity.CENTER);
        GradientDrawable tgBg = new GradientDrawable();
        tgBg.setCornerRadii(getResolvedCornerRadii());
        tgBg.setColor(isQuickMenuOpen ? colActionKey : colKeyNormal);
        if (showKeyBorders) tgBg.setStroke(keyStrokeWidth, colStroke);
        btnToggleMenu.setBackground(tgBg);
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(86, 92);
        tgLp.setMargins(4, 0, 8, 0);
        btnToggleMenu.setLayoutParams(tgLp);
        btnToggleMenu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                isQuickMenuOpen = !isQuickMenuOpen;
                if (!isQuickMenuOpen) isResizeMode = false;
                renderKeyboard();
                updateSuggestions();
            }
        });
        suggestionRow.addView(btnToggleMenu);
    }

    private void renderThreeSlotSuggestionBar(List<String> words, final String emoji, final String inProgressWord) {
        boolean isTextBoxEmpty = TextUtils.isEmpty(inProgressWord);
        if (isTextBoxEmpty) {
            InputConnection icCheck = getCurrentInputConnection();
            if (icCheck != null) {
                CharSequence bef = icCheck.getTextBeforeCursor(4, 0);
                CharSequence aft = icCheck.getTextAfterCursor(4, 0);
                if ((bef != null && bef.length() > 0) || (aft != null && aft.length() > 0)) {
                    isTextBoxEmpty = false;
                }
            }
        }
        if (showBarIcons && isTextBoxEmpty && !isEmoji) {
            LinearLayout.LayoutParams symLp = new LinearLayout.LayoutParams(0, 92, 1.0f);
            symLp.setMargins(4, 0, 4, 0);

            TextView bApp = new TextView(this);
            bApp.setText("\u2699\uFE0E");
            bApp.setTextSize(20);
            bApp.setTextColor(colKeyText);
            bApp.setGravity(Gravity.CENTER);
            bApp.setBackgroundColor(Color.TRANSPARENT);
            bApp.setLayoutParams(new LinearLayout.LayoutParams(symLp));
            bApp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    try {
                        android.content.Intent intent = new android.content.Intent(NothingIME.this, MainActivity.class);
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        startActivity(intent);
                    } catch (Exception ignored) {}
                }
            });
            suggestionRow.addView(bApp);

            boolean ohOn = !"off".equals(oneHandedMode);
            TextView bOh = new TextView(this);
            bOh.setText("\u25E7");
            bOh.setTextSize(20);
            bOh.setTextColor(ohOn ? colActionKey : colKeyText);
            bOh.setGravity(Gravity.CENTER);
            bOh.setBackgroundColor(Color.TRANSPARENT);
            bOh.setLayoutParams(new LinearLayout.LayoutParams(symLp));
            bOh.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    String next = "off".equals(oneHandedMode) ? "left" : ("left".equals(oneHandedMode) ? "right" : "off");
                    oneHandedMode = next;
                    prefs.edit().putString("one_handed_mode", next).apply();
                    renderKeyboard();
                    updateSuggestions();
                }
            });
            suggestionRow.addView(bOh);

            TextView bSz = new TextView(this);
            bSz.setText("\u2195\uFE0E");
            bSz.setTextSize(20);
            bSz.setTextColor(isResizeMode ? colActionKey : colKeyText);
            bSz.setGravity(Gravity.CENTER);
            bSz.setBackgroundColor(Color.TRANSPARENT);
            bSz.setLayoutParams(new LinearLayout.LayoutParams(symLp));
            bSz.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    isResizeMode = !isResizeMode;
                    isQuickMenuOpen = isResizeMode;
                    renderKeyboard();
                    updateSuggestions();
                }
            });
            suggestionRow.addView(bSz);

            TextView bPc = new TextView(this);
            bPc.setText("\u2328\uFE0E");
            bPc.setTextSize(20);
            bPc.setTextColor(isPcMode ? colActionKey : colKeyText);
            bPc.setGravity(Gravity.CENTER);
            bPc.setBackgroundColor(Color.TRANSPARENT);
            bPc.setLayoutParams(new LinearLayout.LayoutParams(symLp));
            bPc.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEY_CLICK, v);
                    isPcMode = !isPcMode;
                    if (!isPcMode) { isCtrlActive = false; isAltActive = false; }
                    updatePcModeRow();
                    renderKeyboard();
                    updateSuggestions();
                }
            });
            suggestionRow.addView(bPc);
            return;
        }
        addLeftShortcutToggleToSuggestionBar();
        final int replaceLength = (inProgressWord != null) ? inProgressWord.length() : 0;

        boolean hasLongPrimary = !words.isEmpty() && words.get(0).length() >= 12;
        if (hasLongPrimary) {
            final String longItem = words.get(0);
            TextView tvLong = new TextView(this);
            tvLong.setText(formatGhostSuggestion(longItem, inProgressWord));
            tvLong.setTextSize(keyFontSize - 2);
            if (activeFont != null) tvLong.setTypeface(activeFont);
            tvLong.setTextColor(colKeyText);
            tvLong.setGravity(Gravity.CENTER);
            tvLong.setSingleLine(true);
            tvLong.setEllipsize(TextUtils.TruncateAt.END);
            tvLong.setPadding(16, 0, 16, 0);
            tvLong.setHapticFeedbackEnabled(true);

            tvLong.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                    hasPressedIndicConsonant = false;
                    InputConnection ic = getCurrentInputConnection();
                    if (ic == null) return;
                    if (replaceLength > 0) ic.deleteSurroundingText(replaceLength, 0);
                    String out = transformTextForSelectedFont(longItem);
                    ic.commitText(out + " ", 1);
                    rememberWord(longItem, true);
                    boolean capsChanged = evaluateAutoCaps();
                    updateSuggestions();
                    if (capsChanged || isIndicLanguage()) renderKeyboard();
                }
            });

            tvLong.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    boolean contains;
                    synchronized (dictLock) { contains = userLearnedWords.contains(longItem); }
                    if (contains) {
                        removeLearnedWord(longItem);
                        vibrateHardware(35, v);
                        Toast.makeText(NothingIME.this, "Removed: " + longItem, Toast.LENGTH_SHORT).show();
                        updateSuggestions();
                        return true;
                    }
                    return false;
                }
            });

            suggestionRow.addView(tvLong, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3.0f));
            return;
        }

        int wordSlots = (emoji != null) ? 2 : 3;

        for (int i = 0; i < wordSlots; i++) {
            final String item = (i < words.size()) ? words.get(i) : "";
            TextView tv = new TextView(this);
            tv.setText(TextUtils.isEmpty(item) ? "" : formatGhostSuggestion(item, inProgressWord));
            tv.setTextSize(keyFontSize - 2);
            if (activeFont != null) tv.setTypeface(activeFont);
            tv.setTextColor(colKeyText);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setHapticFeedbackEnabled(true);

            if (!TextUtils.isEmpty(item)) {
                tv.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                        hasPressedIndicConsonant = false;
                        InputConnection ic = getCurrentInputConnection();
                        if (ic == null) return;
                        if (replaceLength > 0) ic.deleteSurroundingText(replaceLength, 0);
                        String out = transformTextForSelectedFont(item);
                        ic.commitText(out + " ", 1);
                        rememberWord(item, true);
                        boolean capsChanged = evaluateAutoCaps();
                        updateSuggestions();
                        if (capsChanged || isIndicLanguage()) renderKeyboard();
                    }
                });

                tv.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        boolean contains;
                        synchronized (dictLock) { contains = userLearnedWords.contains(item); }
                        if (contains) {
                            removeLearnedWord(item);
                            vibrateHardware(35, v);
                            Toast.makeText(NothingIME.this, "Removed: " + item, Toast.LENGTH_SHORT).show();
                            updateSuggestions();
                            return true;
                        }
                        return false;
                    }
                });
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
            suggestionRow.addView(tv, lp);
        }

        if (emoji != null) {
            TextView tvEmoji = new TextView(this);
            tvEmoji.setText(emoji);
            tvEmoji.setTextSize(20);
            tvEmoji.setGravity(Gravity.CENTER);
            tvEmoji.setHapticFeedbackEnabled(true);

            tvEmoji.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playKeyFeedback(AudioManager.FX_KEYPRESS_STANDARD, v);
                    hasPressedIndicConsonant = false;
                    saveRecentEmoji(emoji);
                    commitRawText(emoji + " ");
                    updateSuggestions();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
            suggestionRow.addView(tvEmoji, lp);
        }
    }

    private void commitRawText(String text) {
        if (handlePcShortcutIfActive(text)) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            ic.commitText(text, 1);
        }
    }

    private void vibrateHardware(int ms, View anchorView) {
        if (vibeDuration <= 0) return;

        try {
            int flags = HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING | HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING;
            if (anchorView != null) {
                anchorView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, flags);
            } else if (rootLayout != null) {
                rootLayout.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, flags);
            }
        } catch (Exception ignored) {}

        if (vibrator != null && vibrator.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
                } else if (Build.VERSION.SDK_INT >= 26) {
                    AudioAttributes audioAttributes = new AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .build();
                    vibrator.vibrate(VibrationEffect.createOneShot(Math.max(ms, 20), 255), audioAttributes);
                } else {
                    vibrator.vibrate(Math.max(ms, 20));
                }
            } catch (Exception ignored) {}
        }
    }

    private void playKeyFeedback(int audioFx, View anchorView) {
        if (soundEnabled && audioManager != null) {
            try {
                audioManager.playSoundEffect(audioFx, soundVolume);
            } catch (Exception ignored) {}
        }
        if (vibeDuration > 0) {
            vibrateHardware(vibeDuration, anchorView);
        }
    }
}
