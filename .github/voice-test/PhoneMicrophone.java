package benboard.voicebox;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Looper;
import java.io.DataInputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Started from adb, not part of any app. Android gives the sound from standard input (44100 Hz, mono,
 * 16 bits) to every app that records with the source for speech recognition. Test only.
 */
public class PhoneMicrophone {
    private static final int RATE = 44100;

    private static class ShellContext extends ContextWrapper {
        ShellContext(Context base) { super(base); }
        @Override public String getPackageName() { return "com.android.shell"; }
        @Override public String getOpPackageName() { return "com.android.shell"; }
        @Override public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(2000).setPackageName("com.android.shell").build();
        }
        @Override public Context getApplicationContext() { return this; }
    }

    private static Context shellContext() throws Exception {
        Class<?> type = Class.forName("android.app.ActivityThread");
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object thread = constructor.newInstance();
        Field current = type.getDeclaredField("sCurrentActivityThread");
        current.setAccessible(true);
        current.set(null, thread);
        Field system = type.getDeclaredField("mSystemThread");
        system.setAccessible(true);
        system.setBoolean(thread, true);
        return new ShellContext((Context) type.getDeclaredMethod("getSystemContext").invoke(thread));
    }

    private static AudioTrack open(Context context) throws Exception {
        String media = "android.media.audiopolicy.";
        Class<?> rules = Class.forName(media + "AudioMixingRule");
        Class<?> rulesBuilder = Class.forName(media + "AudioMixingRule$Builder");
        Class<?> mixType = Class.forName(media + "AudioMix");
        Class<?> mixBuilder = Class.forName(media + "AudioMix$Builder");
        Class<?> policyType = Class.forName(media + "AudioPolicy");
        Class<?> policyBuilder = Class.forName(media + "AudioPolicy$Builder");

        AudioAttributes.Builder source = new AudioAttributes.Builder();
        AudioAttributes.Builder.class.getMethod("setCapturePreset", int.class)
                .invoke(source, MediaRecorder.AudioSource.VOICE_RECOGNITION);
        Object rule = rulesBuilder.getConstructor().newInstance();
        rulesBuilder.getMethod("setTargetMixRole", int.class).invoke(rule, rules.getField("MIX_ROLE_INJECTOR").getInt(null));
        rulesBuilder.getMethod("addRule", AudioAttributes.class, int.class)
                .invoke(rule, source.build(), rules.getField("RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET").getInt(null));

        Object mix = mixBuilder.getConstructor(rules).newInstance(rulesBuilder.getMethod("build").invoke(rule));
        mixBuilder.getMethod("setFormat", AudioFormat.class).invoke(mix, new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build());
        mixBuilder.getMethod("setRouteFlags", int.class).invoke(mix, mixType.getField("ROUTE_FLAG_LOOP_BACK").getInt(null));
        Object builtMix = mixBuilder.getMethod("build").invoke(mix);

        Object policy = policyBuilder.getConstructor(Context.class).newInstance(context);
        policyBuilder.getMethod("setLooper", Looper.class).invoke(policy, Looper.getMainLooper());
        policyBuilder.getMethod("addMix", mixType).invoke(policy, builtMix);
        Object builtPolicy = policyBuilder.getMethod("build").invoke(policy);
        Method register = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyType);
        register.setAccessible(true);
        Object result = register.invoke(null, builtPolicy);
        if ((Integer) result != 0) throw new IllegalStateException("The audio policy was refused: " + result);
        return (AudioTrack) policyType.getMethod("createAudioTrackSource", mixType).invoke(builtPolicy, builtMix);
    }

    private static void send(AudioTrack track) throws Exception {
        track.play();
        System.out.println("READY " + track.getPlayState());
        DataInputStream in = new DataInputStream(System.in);
        byte[] mono = new byte[RATE / 50 * 2];
        byte[] stereo = new byte[mono.length * 2];
        while (true) {
            in.readFully(mono);
            for (int i = 0; i < mono.length; i += 2) {
                stereo[2 * i] = stereo[2 * i + 2] = mono[i];
                stereo[2 * i + 1] = stereo[2 * i + 3] = mono[i + 1];
            }
            int written = track.write(stereo, 0, stereo.length);
            if (written < 0) throw new IllegalStateException("write: " + written);
        }
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        final AudioTrack track = open(shellContext());
        new Thread(() -> {
            try {
                send(track);
            } catch (Throwable e) {
                e.printStackTrace(System.out);
                System.exit(1);
            }
        }).start();
        Looper.loop();
    }
}
