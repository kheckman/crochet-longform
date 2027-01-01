package com.kheckman.crochetlongform;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.Locale;
import java.util.Set;

/** Reads steps aloud with the phone's own voice. Only uses voices that work without the internet, so no text leaves the phone. */
final class Speaker {
    private final Runnable problem;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final TextToSpeech speech;
    private boolean ready;
    private boolean broken;
    /** What to say once the voice has started up, or null. */
    private String waiting;
    private int number;

    /** Runs {@code problem} whenever something should be said but no voice can. */
    Speaker(Context context, Locale locale, Runnable problem) {
        this.problem = problem;
        audio = context.getSystemService(AudioManager.class);
        AudioAttributes sound = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        // Music gets quieter while a step is read.
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).build();
        speech = new TextToSpeech(context.getApplicationContext(), status -> main.post(() -> started(status, locale, sound)));
    }

    private void started(int status, Locale locale, AudioAttributes sound) {
        Voice voice = status == TextToSpeech.SUCCESS ? choose(locale) : null;
        if (voice == null || speech.setVoice(voice) != TextToSpeech.SUCCESS) {
            broken = true;
            if (waiting != null) {
                problem.run();
            }
            return;
        }
        speech.setAudioAttributes(sound);
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                finished(id);
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onError(String id) {
                finished(id);
            }
        });
        ready = true;
        if (waiting != null) {
            say(waiting);
        }
    }

    private void finished(String id) {
        main.post(() -> {
            if (id.equals(String.valueOf(number))) {
                audio.abandonAudioFocusRequest(focus);
            }
        });
    }

    /** The user's own voice if it is English and works offline, or else the best one that does. */
    private Voice choose(Locale locale) {
        speech.setLanguage(locale);
        Voice usual = speech.getVoice();
        if (isUsable(usual)) {
            return usual;
        }
        Set<Voice> voices = speech.getVoices();
        Voice best = null;
        for (Voice voice : voices == null ? Set.<Voice>of() : voices) {
            if (isUsable(voice) && (best == null || score(voice, locale) > score(best, locale))) {
                best = voice;
            }
        }
        return best;
    }

    private static boolean isUsable(Voice voice) {
        return voice != null && voice.getLocale().getLanguage().equals("en") && !voice.isNetworkConnectionRequired()
                && !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    }

    private static int score(Voice voice, Locale locale) {
        return voice.getQuality() + (voice.getLocale().getCountry().equals(locale.getCountry()) ? 1000 : 0);
    }

    void say(String text) {
        if (broken) {
            problem.run();
        } else if (!ready) {
            waiting = text;
        } else {
            waiting = null;
            audio.requestAudioFocus(focus);
            speech.speak(text, TextToSpeech.QUEUE_FLUSH, new Bundle(), String.valueOf(++number));
        }
    }

    void stop() {
        waiting = null;
        if (ready) {
            speech.stop();
        }
        audio.abandonAudioFocusRequest(focus);
    }

    void close() {
        stop();
        speech.shutdown();
    }
}
