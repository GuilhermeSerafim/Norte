package br.com.norte.android;

import android.app.Instrumentation;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.provider.Settings;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;

final class HomeUiCheck {
    static void run(Instrumentation instrumentation) throws Exception {
        LottieComposition opening = LottieCompositionFactory.fromRawResSync(
                instrumentation.getTargetContext(), R.raw.norte_opening).getValue();
        check(opening != null && opening.getDurationFrames() > 0, "Expected a playable Lottie opening");
        Intent launcher = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClass(instrumentation.getTargetContext(), TestActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        TestActivity activity = (TestActivity) instrumentation.startActivitySync(launcher);
        try {
            FutureTask<Void> assertions = new FutureTask<>(() -> {
                View root = activity.findViewById(android.R.id.content);
                boolean allowed = Settings.canDrawOverlays(activity);
                String primary = allowed ? "Iniciar leitura" : "Permitir exibição do painel";
                check(count(root, view -> view instanceof Button && (hasText(view, "Iniciar leitura")
                        || hasText(view, "Permitir exibição do painel"))) == 1,
                        "Expected exactly one visible primary action");
                check(count(root, view -> view instanceof Button && view.isEnabled() && hasText(view, primary)) == 1,
                        "Primary action does not match overlay permission: " + primary);
                check(count(root, view -> hasText(view, "Veja o resumo no app de corridas")) == (allowed ? 0 : 1),
                        "The permission explanation should appear only when overlay permission is missing");
                check(count(root, view -> hasText(view, "Sobreposição permitida")
                        || hasText(view, "Com o carro parado, inicie a leitura e selecione o app de ofertas no Android.")) == 0,
                        "Granted overlay permission should not add a status message");
                check(count(root, view -> hasText(view, "São Paulo (capital) · A leitura continua até você parar")) == 1,
                        "The session label should explain manual stop");
                check(count(root, view -> view.getImportantForAccessibility() != View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        && (hasText(view, "Norte") || "Norte".equals(String.valueOf(view.getContentDescription())))) == 1,
                        "Expected one accessible brand label");
                check(count(root, view -> view instanceof ScrollView && count(view, child ->
                        hasText(child, "Como a oferta é lida")) == 1 && count(view, child -> {
                            if (!(child instanceof TextView)) return false;
                            String copy = ((TextView) child).getText().toString();
                            return copy.contains("descarta a imagem") && copy.contains("pela internet")
                                    && copy.contains("coordenadas");
                        }) == 1) == 1, "Expected the data disclosure inside the scroll view");
                check(count(root, view -> view instanceof TextView
                        && ((TextView) view).getText().toString().contains("raio de 1 km")
                        && ((TextView) view).getText().toString().contains("pedidos feitos de julho a setembro")) == 1,
                        "Expected the coverage and dates in the offer summary explanation");
                check(count(root, view -> hasText(view, "Configurar notificações")) == 0,
                        "Offer summaries belong in the overlay");
                check(activity.getSystemService(NotificationManager.class).getNotificationChannel("norte_ofertas") == null,
                        "Upgrades must retire the old offer channel");
                check(activity.getApplicationInfo().loadIcon(activity.getPackageManager()) instanceof AdaptiveIconDrawable,
                        "Expected an adaptive launcher icon");
                TextView credits = activity.findViewById(R.id.home_map_credits);
                check(credits.getMovementMethod() instanceof LinkMovementMethod, "Expected actionable map credits");
                Spanned creditText = (Spanned) credits.getText();
                URLSpan[] links = creditText.getSpans(0, creditText.length(), URLSpan.class);
                check(links.length == 1 && links[0].getURL().equals("https://www.openstreetmap.org/copyright"),
                        "Expected the map attribution link");
                return null;
            });
            instrumentation.runOnMainSync(assertions);
            assertions.get();
        } finally {
            instrumentation.runOnMainSync(activity::finish);
        }
    }

    private static boolean hasText(View view, String value) {
        return view instanceof TextView && value.contentEquals(((TextView) view).getText());
    }

    private static int count(View view, Predicate<View> predicate) {
        if (!view.isShown()) return 0;
        int total = predicate.test(view) ? 1 : 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) total += count(group.getChildAt(i), predicate);
        }
        return total;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
