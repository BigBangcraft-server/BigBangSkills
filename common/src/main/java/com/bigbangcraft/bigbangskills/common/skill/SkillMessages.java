package com.bigbangcraft.bigbangskills.common.skill;

import java.math.BigDecimal;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

public final class SkillMessages {
    private static final String BASE = "com.bigbangcraft.bigbangskills.common.messages";
    public static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final ResourceBundle PT = ResourceBundle.getBundle(BASE, PT_BR);
    private static final ResourceBundle EN = ResourceBundle.getBundle(BASE, Locale.ENGLISH);
    private SkillMessages() {}

    /** The network speaks Portuguese even when Minecraft reports its en_us default. */
    public static Locale locale(String language) {
        String setting = System.getProperty("bigbangskills.language", "pt_BR");
        String requested = "client".equalsIgnoreCase(setting) ? language : setting;
        return requested != null && "en".equals(Locale.forLanguageTag(requested.replace('_', '-')).getLanguage())
                ? Locale.US : PT_BR;
    }

    public static String number(BigDecimal value, Locale locale) {
        var decimal = value.stripTrailingZeros().toPlainString();
        return english(locale) ? decimal : decimal.replace('.', ',');
    }

    private static boolean english(Locale locale) {
        return locale != null && "en".equals(locale.getLanguage());
    }

    public static String text(String key, Locale locale, Object... arguments) {
        var bundle = english(locale) ? EN : PT;
        var template = bundle.containsKey(key) ? bundle.getString(key) : key;
        return arguments.length == 0 ? template : new MessageFormat(template, english(locale) ? Locale.US : PT_BR).format(arguments);
    }
}
