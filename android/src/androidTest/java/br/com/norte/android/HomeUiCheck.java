package br.com.norte.android;

import android.app.Instrumentation;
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
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;

final class HomeUiCheck {
    static void run(Instrumentation instrumentation) throws Exception {
        Intent launcher = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClass(instrumentation.getTargetContext(), TestActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        TestActivity activity = (TestActivity) instrumentation.startActivitySync(launcher);
        try {
            FutureTask<Void> assertions = new FutureTask<>(() -> {
                View root = activity.findViewById(android.R.id.content);
                boolean allowed = Settings.canDrawOverlays(activity);
                String primary = allowed ? "Iniciar leitura" : "Permitir sobreposição";
                check(count(root, view -> view instanceof Button && (hasText(view, "Iniciar leitura")
                        || hasText(view, "Permitir sobreposição")
                        || hasText(view, "Permitir exibição sobre outros apps")
                        || hasText(view, "Sobreposição permitida"))) == 1,
                        "Expected exactly one visible primary action");
                check(count(root, view -> view instanceof Button && view.isEnabled() && hasText(view, primary)) == 1,
                        "Primary action does not match overlay permission: " + primary);
                check(count(root, view -> view.getImportantForAccessibility() != View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        && (hasText(view, "Norte") || "Norte".equals(String.valueOf(view.getContentDescription())))) == 1,
                        "Expected one accessible brand label");
                check(count(root, view -> view instanceof ScrollView && count(view, child ->
                        hasText(child, "Como seus dados são usados")) == 1 && count(view, child -> {
                            if (!(child instanceof TextView)) return false;
                            String copy = ((TextView) child).getText().toString();
                            return copy.contains("OCR") && copy.contains("Photon") && copy.contains("roteador");
                        }) == 1) == 1, "Expected the data disclosure inside the scroll view");
                check(activity.getApplicationInfo().loadIcon(activity.getPackageManager()) instanceof AdaptiveIconDrawable,
                        "Expected an adaptive launcher icon");
                TextView sources = activity.findViewById(R.id.home_sources);
                check(sources.getMovementMethod() instanceof LinkMovementMethod, "Expected actionable sources");
                Spanned sourceText = (Spanned) sources.getText();
                URLSpan[] links = sourceText.getSpans(0, sourceText.length(), URLSpan.class);
                check(links.length == 4, "Expected four links to primary sources");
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
