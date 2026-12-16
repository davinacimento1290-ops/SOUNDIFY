package com.soundify.app;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** On-device, non-generative lyric translation that preserves LRC timestamps and metadata. */
final class LyricsTranslationEngine {
    private static final Pattern TIMESTAMP_PREFIX = Pattern.compile("^((?:\\s*\\[[0-9]{1,3}:[0-9]{2}(?:[.,:][0-9]{1,3})?\\])+\\s*)(.*)$");
    private static final Pattern METADATA = Pattern.compile("^\\s*\\[[a-zA-Z]+:.*\\]\\s*$");

    private LyricsTranslationEngine() { }

    static String translate(String lyrics, String targetTag) throws Exception {
        if (lyrics == null || lyrics.trim().isEmpty()) {
            throw new IllegalArgumentException("Não há letra para traduzir.");
        }
        if (!"pt".equals(targetTag) && !"en".equals(targetTag)) {
            throw new IllegalArgumentException("Idioma de destino não suportado.");
        }

        String sample = lyrics.replaceAll("\\[[0-9]{1,3}:[0-9]{2}(?:[.,:][0-9]{1,3})?\\]", " ")
                .replaceAll("\\[[a-zA-Z]+:.*?\\]", " ")
                .replaceAll("\\s+", " ").trim();
        if (sample.length() > 4000) sample = sample.substring(0, 4000);
        if (sample.isEmpty()) throw new IllegalStateException("A letra não contém texto traduzível.");

        LanguageIdentifier identifier = null;
        Translator translator = null;
        try {
            identifier = LanguageIdentification.getClient();
            String detected = Tasks.await(identifier.identifyLanguage(sample));
            if (detected == null || "und".equals(detected)) {
                throw new IllegalStateException("Não foi possível identificar o idioma da letra.");
            }
            String sourceCode = TranslateLanguage.fromLanguageTag(detected);
            String targetCode = "pt".equals(targetTag)
                    ? TranslateLanguage.PORTUGUESE : TranslateLanguage.ENGLISH;
            if (sourceCode == null || !TranslateLanguage.getAllLanguages().contains(sourceCode)) {
                throw new IllegalStateException("O idioma detectado não é compatível com a tradução local: " + detected);
            }
            if (sourceCode.equals(targetCode)) return lyrics;

            TranslatorOptions options = new TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode)
                    .setTargetLanguage(targetCode)
                    .build();
            translator = Translation.getClient(options);
            Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()));

            String[] lines = lyrics.split("\\r?\\n", -1);
            StringBuilder output = new StringBuilder();
            for (String line : lines) {
                Matcher matcher = TIMESTAMP_PREFIX.matcher(line);
                String prefix = "";
                String body = line;
                if (matcher.matches()) {
                    prefix = matcher.group(1);
                    body = matcher.group(2);
                } else if (METADATA.matcher(line).matches()) {
                    if (output.length() > 0) output.append((char) 10);
                    output.append(line);
                    continue;
                }
                String translated = body.trim().isEmpty() ? body : Tasks.await(translator.translate(body));
                if (output.length() > 0) output.append((char) 10);
                output.append(prefix).append(translated);
            }
            return output.toString();
        } finally {
            if (translator != null) translator.close();
            if (identifier != null) identifier.close();
        }
    }
}
