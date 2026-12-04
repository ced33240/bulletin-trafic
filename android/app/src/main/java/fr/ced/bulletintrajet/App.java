package fr.ced.bulletintrajet;

import android.app.Application;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;

/** Garde la trace d'un plantage pour l'afficher au lancement suivant. */
public class App extends Application {
    static final String CRASH_FILE = "dernier_plantage.txt";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try (PrintWriter w = new PrintWriter(new FileWriter(new File(getFilesDir(), CRASH_FILE)))) {
                w.println("Version " + BuildConfig.VERSION_NAME);
                e.printStackTrace(w);
            } catch (Exception ignored) {
            }
            if (previous != null) previous.uncaughtException(t, e);
        });
    }
}
