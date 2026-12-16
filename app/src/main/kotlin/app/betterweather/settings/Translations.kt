package app.betterweather.settings

/** The text tables, one per language, loaded the first time that language is shown. */
object Translations {
    fun of(l: Lang): Map<String, String>? = when (l) {
        Lang.EN -> null
        Lang.DE -> DE_TEXTS
        Lang.FR -> FR_TEXTS
        Lang.ES -> ES_TEXTS
        Lang.IT -> IT_TEXTS
        Lang.PT -> PT_TEXTS
        Lang.NL -> NL_TEXTS
        Lang.PL -> PL_TEXTS
        Lang.CS -> CS_TEXTS
        Lang.SV -> SV_TEXTS
        Lang.DA -> DA_TEXTS
        Lang.NB -> NB_TEXTS
        Lang.FI -> FI_TEXTS
        Lang.EL -> EL_TEXTS
        Lang.HU -> HU_TEXTS
        Lang.RO -> RO_TEXTS
        Lang.TR -> TR_TEXTS
        Lang.RU -> RU_TEXTS
        Lang.UK -> UK_TEXTS
        Lang.AR -> AR_TEXTS
        Lang.HE -> HE_TEXTS
        Lang.FA -> FA_TEXTS
        Lang.HI -> HI_TEXTS
        Lang.ID -> ID_TEXTS
        Lang.MS -> MS_TEXTS
        Lang.VI -> VI_TEXTS
        Lang.TH -> TH_TEXTS
        Lang.JA -> JA_TEXTS
        Lang.KO -> KO_TEXTS
        Lang.ZH_HANS -> ZH_HANS_TEXTS
        Lang.ZH_HANT -> ZH_HANT_TEXTS
    }
}
