package br.com.norte.android;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;

final class OverlayUiCheck {
    private static final String LONG_ADDRESS = "Avenida Professor Antônio de Almeida da Silva, "
            + "entrada pelo portão principal do terminal de transporte no bairro de São Paulo";
    private static final String ROUTE_SUMMARY = "Pedidos de tapa-buraco em ruas do percurso estimado";
    private static final String ROUTE_END = "Fim dos registros do caminho.";
    private static final String UPDATED_ROUTE_END = "Registros do caminho atualizados.";
    private static final String LONG_ROUTE = String.join("", Collections.nCopies(24,
            "Pedido registrado no caminho estimado, com data e fonte.\n")) + ROUTE_END;

    static void run(Instrumentation instrumentation) throws Exception {
        FutureTask<Void> assertions = new FutureTask<>(() -> {
            verifyPanel(instrumentation.getTargetContext(), 1f);
            verifyPanel(instrumentation.getTargetContext(), 2f);
            return null;
        });
        instrumentation.runOnMainSync(assertions);
        assertions.get();
    }

    private static void verifyPanel(Context context, float fontScale) {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.fontScale = fontScale;
        Context themed = context.createConfigurationContext(config);
        int width = dp(themed, 320);
        int usableHeight = dp(themed, 432);
        int[] stopCalls = {0};
        OfferPanelLayout panel = new OfferPanelLayout(themed, () -> stopCalls[0]++);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        panel.fitWindow(params, width, usableHeight);
        check(params.width == dp(themed, 235), "Panel width changed");

        layout(panel, params, usableHeight);
        checkBounds(panel, params, usableHeight, fontScale, "waiting");
        checkVisibleAction(themed, panel, "Parar");
        check(find(panel, v -> text(v).contains("aguardando uma oferta")) != null, "Missing waiting state");

        DestinationPresentation destination = DestinationPresentation.from(null, null, LONG_ADDRESS, true, true);
        panel.renderOffer(1, destination, "Calculando rota…", null);
        layout(panel, params, usableHeight);
        View destinationRow = find(panel, v -> text(v).contains("Alerta da Uber"));
        View route = find(panel, v -> text(v).contains("Calculando rota"));
        check(destinationRow != null && route != null, "Missing destination before route");
        Rect destinationBounds = boundsIn(panel, destinationRow);
        check(destinationBounds.bottom <= boundsIn(panel, route).top, "Destination must appear above the route");
        panel.suspendOffer();
        check(find(panel, v -> text(v).contains("Alerta da Uber")) == null, "Old offer visible during reconfirmation");

        RoutePavementClient.Result pavement = new RoutePavementClient.Result(ROUTE_SUMMARY, LONG_ROUTE, true);
        panel.renderOffer(1, destination, ROUTE_SUMMARY, pavement);
        layout(panel, params, usableHeight);
        checkBounds(panel, params, usableHeight, fontScale, "summary");
        check(find(panel, v -> text(v).contains(ROUTE_SUMMARY)) != null, "Missing resolved route");
        checkVisibleAction(themed, panel, "Parar");
        checkVisibleAction(themed, panel, "Detalhes").performClick();

        layout(panel, params, usableHeight);
        checkBounds(panel, params, usableHeight, fontScale, "details");
        Button stop = checkVisibleAction(themed, panel, "Parar");
        Rect stopPosition = boundsIn(panel, stop);
        ScrollView body = (ScrollView) find(panel, v -> v instanceof ScrollView);
        check(body != null && body.canScrollVertically(1), "Long details must scroll");
        check(find(body, v -> text(v).contains(LONG_ADDRESS)) != null, "Missing long destination");
        check(find(body, v -> text(v).contains(ROUTE_END)) != null, "Route details were truncated");
        body.scrollTo(0, body.getChildAt(0).getHeight());
        check(body.getScrollY() > 0 && !body.canScrollVertically(1), "Cannot reach the end of details");
        check(stopPosition.equals(boundsIn(panel, stop)), "Stop action moved while the body scrolled");

        body.scrollTo(0, body.getScrollY() / 2);
        int scrollBeforeUpdate = body.getScrollY();
        check(scrollBeforeUpdate > 0, "Expected details to be scrolled before the update");
        RoutePavementClient.Result updated = new RoutePavementClient.Result(
                ROUTE_SUMMARY, LONG_ROUTE.replace(ROUTE_END, UPDATED_ROUTE_END), true);
        panel.renderOffer(1, destination, ROUTE_SUMMARY, updated);
        layout(panel, params, usableHeight);
        checkVisibleAction(themed, panel, "Recolher");
        check(body.getScrollY() == scrollBeforeUpdate, "Same offer lost its scroll position");
        check(find(body, v -> text(v).contains(UPDATED_ROUTE_END)) != null, "Open details did not update");
        check(find(body, v -> text(v).contains(ROUTE_END)) == null, "Open details retained the previous route");

        panel.suspendOffer();
        layout(panel, params, usableHeight);
        check(find(body, v -> text(v).contains(LONG_ADDRESS) || text(v).contains(UPDATED_ROUTE_END)) == null,
                "Expanded offer details remained visible during reconfirmation");
        check(find(panel, v -> v instanceof Button && ("Detalhes".equals(text(v)) || "Recolher".equals(text(v)))) == null,
                "Details action remained visible during reconfirmation");
        checkVisibleAction(themed, panel, "Parar").performClick();
        check(stopCalls[0] == 1, "Stop callback did not work during reconfirmation");

        panel.renderOffer(1, destination, ROUTE_SUMMARY, updated);
        layout(panel, params, usableHeight);
        checkVisibleAction(themed, panel, "Recolher").performClick();

        layout(panel, params, usableHeight);
        check(find(panel, v -> text(v).contains(ROUTE_SUMMARY)) != null, "Collapse did not restore summary");
        checkVisibleAction(themed, panel, "Detalhes").performClick();
        layout(panel, params, usableHeight);
        body.scrollTo(0, body.getChildAt(0).getHeight());
        check(body.getScrollY() > 0, "Expected the old offer to be expanded and scrolled before replacement");

        DestinationPresentation next = DestinationPresentation.from(null, null, "Outro destino", false, true);
        panel.renderOffer(2, next, "Calculando rota…", null);
        layout(panel, params, usableHeight);
        checkVisibleAction(themed, panel, "Detalhes");
        check(find(panel, v -> v instanceof Button && "Recolher".equals(text(v))) == null,
                "New offer inherited the expanded state");
        check(body.getScrollY() == 0, "New offer inherited the previous scroll position");
        check(find(panel, v -> text(v).contains(ROUTE_END) || text(v).contains(UPDATED_ROUTE_END)
                        || text(v).contains(ROUTE_SUMMARY)) == null,
                "New offer inherited the previous route");

        checkVisibleAction(themed, panel, "Parar").performClick();
        check(stopCalls[0] == 2, "Stop callback was not called exactly once per click");

        int narrowWidth = dp(themed, 216);
        panel.fitWindow(params, narrowWidth, usableHeight);
        layout(panel, params, usableHeight);
        check(params.width == narrowWidth, "Panel width exceeds the available space");
        checkVisibleAction(themed, panel, "Parar");
        checkVisibleAction(themed, panel, "Detalhes");
    }

    private static void layout(View panel, WindowManager.LayoutParams params, int height) {
        panel.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
    }

    private static void checkBounds(View panel, WindowManager.LayoutParams params,
                                    int usableHeight, float fontScale, String state) {
        int bottom = params.y + panel.getMeasuredHeight();
        check(bottom <= usableHeight / 2,
                state + " panel bottom " + bottom + " exceeds midpoint " + usableHeight / 2 + " at font " + fontScale);
    }

    private static Button checkVisibleAction(Context context, View panel, String label) {
        Button button = (Button) find(panel, v -> v instanceof Button && label.equals(text(v)));
        check(button != null && button.isEnabled(), "Missing action " + label);
        int minimum = dp(context, 48);
        check(button.getWidth() >= minimum && button.getHeight() >= minimum, "Small touch target " + label);
        Rect bounds = boundsIn((ViewGroup) panel, button);
        check(bounds.left >= 0 && bounds.right <= panel.getWidth()
                        && bounds.top >= 0 && bounds.bottom <= panel.getHeight(),
                "Action clipped: " + label);
        return button;
    }

    private static Rect boundsIn(ViewGroup panel, View child) {
        Rect bounds = new Rect(0, 0, child.getWidth(), child.getHeight());
        panel.offsetDescendantRectToMyCoords(child, bounds);
        return bounds;
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static View find(View view, Predicate<View> selector) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (selector.test(view)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                View found = find(group.getChildAt(index), selector);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String text(View view) {
        return view instanceof TextView ? ((TextView) view).getText().toString() : "";
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
