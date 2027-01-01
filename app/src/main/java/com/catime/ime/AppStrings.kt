package com.catime.ime

import android.content.Context
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.KeyboardLayoutMode
import java.util.Locale

enum class UiLanguage(val id: String, val badgeLabel: String) {
    AUTO("auto", "Auto"),
    EN("en", "EN"),
    ZH("zh", "中文"),
    AR("ar", "العربية");

    fun next(): UiLanguage = when (this) {
        AUTO -> EN
        EN -> ZH
        ZH -> AR
        AR -> AUTO
    }

    companion object {
        fun fromId(id: String?): UiLanguage = values().firstOrNull { it.id == id } ?: AUTO

        fun isSystemChinese(): Boolean =
            Locale.getDefault().language.lowercase().startsWith("zh")

        fun isSystemArabic(): Boolean =
            Locale.getDefault().language.lowercase().startsWith("ar")

        fun resolveEffective(pref: UiLanguage): UiLanguage {
            if (pref != AUTO) return pref
            return when {
                isSystemArabic() -> AR
                isSystemChinese() -> ZH
                else -> EN
            }
        }
    }
}

data class LocalizedCopy(
    val lang: UiLanguage,
    val appTitle: String,
    val appSubtitle: String,
    val statusReady: String,
    val statusEnabled: String,
    val statusDisabled: String,
    val chooseCatTitle: String,
    val chooseCatHint: String,
    val step1Title: String,
    val step1Desc: String,
    val step1CtaTodo: String,
    val step1CtaDone: String,
    val step2Title: String,
    val step2Desc: String,
    val step2CtaTodo: String,
    val step2CtaDone: String,
    val playgroundTitle: String,
    val playgroundNormalHint: String,
    val playgroundPwdHint: String,
    val footerCredit: String,
    // Panel headers
    val panelLayouts: String,
    val panelSettings: String,
    val panelCats: String,
    val panelEmoji: String,
    // Layout cards
    val badgeCurrent: String,
    val badgeSwitch: String,
    // Settings tiles
    val setSound: String,
    val setHaptic: String,
    val setBtMute: String,
    val setTheme: String,
    val setUiLang: String,
    val setSwitchIme: String,
    val setSwitchImeSub: String,
    val setAuthor: String,
    val stateOn: String,
    val stateMuted: String,
    val stateOff: String,
    val stateDark: String,
    val stateLight: String,
    // Key labels
    val keySend: String,
    val keySearch: String,
    val keyGo: String,
    val keyNext: String,
    val keyDone: String,
    val keyConfirm: String,
    val keySpace: String,
    val keyClear: String,
    val keySymbols: String,
    val keyReturn: String,
    // Quick phrases
    val quickPhrases: List<String>
)

object AppStrings {

    fun current(context: Context): LocalizedCopy {
        val pref = CatSkinStore.getUiLanguage(context)
        return forLang(UiLanguage.resolveEffective(pref))
    }

    fun uiLangLabel(pref: UiLanguage, effective: UiLanguage): String = when (pref) {
        UiLanguage.AUTO -> when (effective) {
            UiLanguage.ZH -> "跟随系统 (中文)"
            UiLanguage.AR -> "تلقائي (العربية)"
            else -> "Auto (EN)"
        }
        UiLanguage.EN -> "English"
        UiLanguage.ZH -> "简体中文"
        UiLanguage.AR -> "العربية"
    }

    fun catName(skin: CatSkin, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (skin) {
            CatSkin.BLACK -> "小黑猫"
            CatSkin.ORANGE -> "大橘猫"
            CatSkin.CALICO -> "三花猫"
            CatSkin.SIAMESE -> "暹罗猫"
        }
        UiLanguage.AR -> when (skin) {
            CatSkin.BLACK -> "قط أسود"
            CatSkin.ORANGE -> "قط برتقالي"
            CatSkin.CALICO -> "قط مرقّط"
            CatSkin.SIAMESE -> "قط سيامي"
        }
        else -> when (skin) {
            CatSkin.BLACK -> "Black Cat"
            CatSkin.ORANGE -> "Tabby"
            CatSkin.CALICO -> "Calico"
            CatSkin.SIAMESE -> "Siamese"
        }
    }

    fun catTag(skin: CatSkin, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (skin) {
            CatSkin.BLACK -> "经典原版"
            CatSkin.ORANGE -> "虎斑胖橘"
            CatSkin.CALICO -> "异色双爪"
            CatSkin.SIAMESE -> "挖煤蓝瞳"
        }
        UiLanguage.AR -> when (skin) {
            CatSkin.BLACK -> "الكلاسيكي الأصلي"
            CatSkin.ORANGE -> "قط مخطط دافئ"
            CatSkin.CALICO -> "مخالب ثنائية اللون"
            CatSkin.SIAMESE -> "عيون زرقاء لامعة"
        }
        else -> when (skin) {
            CatSkin.BLACK -> "Classic Shadow"
            CatSkin.ORANGE -> "Warm Tabby"
            CatSkin.CALICO -> "Two-Tone Paws"
            CatSkin.SIAMESE -> "Sapphire Eyes"
        }
    }

    fun layoutTitle(mode: KeyboardLayoutMode, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "拼音 9 宫格"
            KeyboardLayoutMode.PINYIN_26 -> "拼音 26 键"
            KeyboardLayoutMode.ENGLISH_26 -> "英文 26 键"
            KeyboardLayoutMode.ARABIC -> "阿拉伯语键盘"
        }
        UiLanguage.AR -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "بينيين 9 مفاتيح"
            KeyboardLayoutMode.PINYIN_26 -> "بينيين 26 مفتاحاً"
            KeyboardLayoutMode.ENGLISH_26 -> "الإنجليزية 26 مفتاحاً"
            KeyboardLayoutMode.ARABIC -> "لوحة المفاتيح العربية"
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "Pinyin 9-Grid"
            KeyboardLayoutMode.PINYIN_26 -> "Pinyin 26-Key"
            KeyboardLayoutMode.ENGLISH_26 -> "English 26-Key"
            KeyboardLayoutMode.ARABIC -> "Arabic Keyboard"
        }
    }

    fun layoutSubtitle(mode: KeyboardLayoutMode, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "单手大键 · 左侧音节筛选"
            KeyboardLayoutMode.PINYIN_26 -> "标准全键 · 大写字母显示"
            KeyboardLayoutMode.ENGLISH_26 -> "英文直输 · 双击空格出句号"
            KeyboardLayoutMode.ARABIC -> "标准阿拉伯语 · 音符与长按变体"
        }
        UiLanguage.AR -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "لوحة T9 بيد واحدة · تصفية المقاطع"
            KeyboardLayoutMode.PINYIN_26 -> "لوحة كاملة · حروف كبيرة"
            KeyboardLayoutMode.ENGLISH_26 -> "كتابة مباشرة · مسافة مزدوجة للنقطة"
            KeyboardLayoutMode.ARABIC -> "عربي قياسي · تشكيل وهمزات ورموز"
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "One-hand T9 · Syllable filter"
            KeyboardLayoutMode.PINYIN_26 -> "Full QWERTY · Uppercase keys"
            KeyboardLayoutMode.ENGLISH_26 -> "Direct QWERTY · Double-space ."
            KeyboardLayoutMode.ARABIC -> "Standard Arabic · Tashkeel & variants"
        }
    }

    fun forLang(lang: UiLanguage): LocalizedCopy = when (lang) {
        UiLanguage.ZH -> LocalizedCopy(
            lang = UiLanguage.ZH,
            appTitle = "猫咪输入法",
            appSubtitle = "纯离线本地输入 · 零联网权限 · 4 只猫咪随时换",
            statusReady = "已就绪 · 点击下方输入框体验",
            statusEnabled = "已开启 · 请点击第 2 步切换键盘",
            statusDisabled = "未启用 · 2 步快速开启猫咪输入法",
            chooseCatTitle = "选择你的键盘猫咪",
            chooseCatHint = "键盘顶栏也可随时切",
            step1Title = "在系统设置中开启",
            step1Desc = "启用「猫咪输入法」服务",
            step1CtaTodo = "去开启",
            step1CtaDone = "已开启",
            step2Title = "切换为猫咪输入法",
            step2Desc = "设为当前键盘立即体验",
            step2CtaTodo = "去切换",
            step2CtaDone = "使用中",
            playgroundTitle = "即时手感测试",
            playgroundNormalHint = "试试快速连打、长按退格生气、或 30 连击…",
            playgroundPwdHint = "密码框测试：小猫会自动双手捂眼防窥",
            footerCredit = "Crafted by  X: @maobao_ai",
            panelLayouts = "键盘布局",
            panelSettings = "快捷设置",
            panelCats = "选择猫咪",
            panelEmoji = "表情与短语",
            badgeCurrent = "当前使用 ✓",
            badgeSwitch = "切换",
            setSound = "按键音效",
            setHaptic = "按键震动",
            setBtMute = "蓝牙自动静音",
            setTheme = "键盘主题",
            setUiLang = "界面语言",
            setSwitchIme = "切换输入法",
            setSwitchImeSub = "系统键盘列表",
            setAuthor = "关于作者",
            stateOn = "已开启",
            stateMuted = "已静音",
            stateOff = "已关闭",
            stateDark = "深色模式",
            stateLight = "浅色模式",
            keySend = "发送",
            keySearch = "搜索",
            keyGo = "前往",
            keyNext = "下一项",
            keyDone = "完成",
            keyConfirm = "确认",
            keySpace = "空格",
            keyClear = "重输",
            keySymbols = "符号",
            keyReturn = "返回",
            quickPhrases = listOf(
                "好的收到～", "稍等一下马上到！", "哈哈哈哈哈太好笑了", "辛苦啦！",
                "在干嘛呢？", "晚安好梦 🌙", "吃了吗？", "喵喵喵 🐾"
            )
        )

        UiLanguage.AR -> LocalizedCopy(
            lang = UiLanguage.AR,
            appTitle = "لوحة مفاتيح القطة",
            appSubtitle = "تعمل دون إنترنت بالكامل · بلا أذونات شبكة · 4 قطط قابلة للتبديل",
            statusReady = "جاهزة · اضغط على حقل النص أدناه للتجربة",
            statusEnabled = "مُفعّلة · اضغط على الخطوة 2 للتبديل",
            statusDisabled = "غير مفعّلة · فعّل لوحة مفاتيح القطة في خطوتين",
            chooseCatTitle = "اختر قطتك للوحة المفاتيح",
            chooseCatHint = "يمكن التبديل من الشريط العلوي",
            step1Title = "التفعيل من إعدادات النظام",
            step1Desc = "فعّل خدمة «لوحة مفاتيح القطة»",
            step1CtaTodo = "تفعيل",
            step1CtaDone = "مُفعّلة",
            step2Title = "التبديل إلى لوحة مفاتيح القطة",
            step2Desc = "اخترها كلوحة المفاتيح النشطة",
            step2CtaTodo = "تبديل",
            step2CtaDone = "نشطة",
            playgroundTitle = "مساحة التجربة الفورية",
            playgroundNormalHint = "اكتب بسرعة لترى قطرات العرق، اضغط مطوّلاً على الحذف، أو حقق 30 نقرة متتالية…",
            playgroundPwdHint = "تجربة كلمة المرور: القطة تغطي عينيها للخصوصية",
            footerCredit = "Crafted by  X: @maobao_ai",
            panelLayouts = "تخطيط لوحة المفاتيح",
            panelSettings = "إعدادات سريعة",
            panelCats = "اختر القطة",
            panelEmoji = "الرموز والعبارات",
            badgeCurrent = "نشطة ✓",
            badgeSwitch = "تبديل",
            setSound = "صوت المفاتيح",
            setHaptic = "الاهتزاز",
            setBtMute = "كتم تلقائي بالبلوتوث",
            setTheme = "المظهر",
            setUiLang = "لغة الواجهة",
            setSwitchIme = "تبديل لوحة المفاتيح",
            setSwitchImeSub = "قائمة لوحات النظام",
            setAuthor = "المطوّر",
            stateOn = "مُفعّل",
            stateMuted = "صامت",
            stateOff = "متوقف",
            stateDark = "داكن",
            stateLight = "فاتح",
            keySend = "إرسال",
            keySearch = "بحث",
            keyGo = "انتقال",
            keyNext = "التالي",
            keyDone = "تم",
            keyConfirm = "تأكيد",
            keySpace = "مسافة",
            keyClear = "مسح",
            keySymbols = "رموز",
            keyReturn = "أبج",
            quickPhrases = listOf(
                "حسناً، تم!", "في الطريق!", "ههههه رائع 😂", "شكراً جزيلاً!",
                "كيف حالك؟", "تصبح على خير 🌙", "فهمت 👍", "مياو مياو 🐾"
            )
        )

        else -> LocalizedCopy(
            lang = UiLanguage.EN,
            appTitle = "Cat Keyboard",
            appSubtitle = "100% Offline · Zero Internet Permission · 4 Selectable Cats",
            statusReady = "Ready · Tap the box below to try it out",
            statusEnabled = "Enabled · Tap Step 2 to switch keyboard",
            statusDisabled = "Not active · Enable Cat Keyboard in 2 steps",
            chooseCatTitle = "Choose Your Keyboard Cat",
            chooseCatHint = "Switch anytime in toolbar",
            step1Title = "Enable in System Settings",
            step1Desc = "Turn on \"Cat Keyboard\" service",
            step1CtaTodo = "Enable",
            step1CtaDone = "Enabled",
            step2Title = "Switch to Cat Keyboard",
            step2Desc = "Select as your active keyboard",
            step2CtaTodo = "Switch",
            step2CtaDone = "Active",
            playgroundTitle = "Live Typing Playground",
            playgroundNormalHint = "Type fast for sweat drops, hold delete for angry eyes, hit 30 combo…",
            playgroundPwdHint = "Password test: Cat covers its eyes for privacy",
            footerCredit = "Crafted by  X: @maobao_ai",
            panelLayouts = "Keyboard Layout",
            panelSettings = "Quick Settings",
            panelCats = "Choose Cat",
            panelEmoji = "Emoji & Phrases",
            badgeCurrent = "Active ✓",
            badgeSwitch = "Use",
            setSound = "Key Sound",
            setHaptic = "Haptics",
            setBtMute = "BT Auto-Mute",
            setTheme = "Theme",
            setUiLang = "Language",
            setSwitchIme = "Switch IME",
            setSwitchImeSub = "System keyboard list",
            setAuthor = "Creator",
            stateOn = "On",
            stateMuted = "Muted",
            stateOff = "Off",
            stateDark = "Dark",
            stateLight = "Light",
            keySend = "Send",
            keySearch = "Search",
            keyGo = "Go",
            keyNext = "Next",
            keyDone = "Done",
            keyConfirm = "OK",
            keySpace = "space",
            keyClear = "Clear",
            keySymbols = "#+=",
            keyReturn = "ABC",
            quickPhrases = listOf(
                "Sounds good!", "On my way!", "Haha love it 😂", "Thank you!",
                "What's up?", "Good night 🌙", "Got it 👍", "Meow meow 🐾"
            )
        )
    }
}
