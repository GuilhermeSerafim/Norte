package br.com.norte.android;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;

final class OverlayUiCheck {
    private static final String ADDRESS = "Avenida Professor Antônio de Almeida da Silva, São Paulo";
    private static final String STREET = "Rua Professora Maria Aparecida de Almeida e Silva";
    private static final LocalDate SOURCE_DATE = LocalDate.of(2026, 10, 13);

    static void run(Instrumentation instrumentation) throws Exception {
        FutureTask<Void> assertions = new FutureTask<>(() -> {
            for (float fontScale : new float[] {1f, 2f}) {
                verifyPanel(instrumentation.getTargetContext(), fontScale, 216, 432);
                verifyPanel(instrumentation.getTargetContext(), fontScale, 375, 432);
                verifyPanel(instrumentation.getTargetContext(), fontScale, 432, 216);
            }
            return null;
        });
        instrumentation.runOnMainSync(assertions);
        assertions.get();
    }

    private static void verifyPanel(Context context, float fontScale, int widthDp, int heightDp) {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.fontScale = fontScale;
        config.orientation = widthDp < heightDp
                ? Configuration.ORIENTATION_PORTRAIT : Configuration.ORIENTATION_LANDSCAPE;
        Context themed = context.createConfigurationContext(config);
        int width = dp(themed, widthDp);
        int height = dp(themed, heightDp);
        OfferPanelLayout panel = new OfferPanelLayout(themed);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        panel.fitWindow(params, width, height);
        check(params.width == ViewGroup.LayoutParams.WRAP_CONTENT
                        && params.height == ViewGroup.LayoutParams.WRAP_CONTENT,
                "Window must wrap panel content");
        check(params.x == dp(themed, 6) && params.y == dp(themed, 6),
                "Window must keep the expected insets");
        check(panel.getVisibility() == View.GONE, "Idle panel must be gone");

        DestinationContext.Safety zero = new DestinationContext.Safety(0, 0, 0, "outubro", SOURCE_DATE);
        DestinationPresentation normal = DestinationPresentation.from(zero, null, ADDRESS, false, true);
        DestinationPresentation pending = DestinationPresentation.from(null, null, ADDRESS, false, true);
        AddressGeocoder.Match failed = new AddressGeocoder.Match(null, AddressGeocoder.UNAVAILABLE);
        DestinationPresentation missing = DestinationPresentation.from(null, failed, ADDRESS, false, true);
        RoutePavementClient.Result full =
                RoutePavementClient.Result.forRoute(false, SOURCE_DATE, Collections.emptyList());
        RoutePavementClient.Result partial =
                RoutePavementClient.Result.forRoute(true, SOURCE_DATE, Collections.emptyList());
        RoutePavementClient.Result unavailable = RoutePavementClient.Result.unavailable();
        RoutePavementClient.Result repair =
                RoutePavementClient.Result.forRoute(true, SOURCE_DATE, Collections.singletonList(STREET));

        panel.renderOffer(pending, null);
        check(panel.getVisibility() == View.GONE, "Pending offer must be hidden");
        panel.renderOffer(normal, full);
        check(panel.getVisibility() == View.GONE, "Confirmed normal offer must be hidden");

        panel.renderOffer(normal, partial);
        findRow(panel, themed.getString(R.string.norte_panel_partial));
        panel.renderOffer(normal, unavailable);
        findRow(panel, themed.getString(R.string.norte_panel_no_route));
        panel.renderOffer(missing, full);
        findRow(panel, themed.getString(R.string.norte_panel_no_destination));
        panel.renderOffer(missing, unavailable);
        findRow(panel, themed.getString(R.string.norte_panel_no_coverage));

        DestinationContext.Safety history = new DestinationContext.Safety(2, 1, 0, "outubro", SOURCE_DATE);
        DestinationPresentation records = DestinationPresentation.from(history, null, ADDRESS, true, true);
        panel.renderOffer(records, repair);
        layout(panel, width, height);
        checkBounds(panel, params, width, height, fontScale);
        TextView destinationRow = findRow(panel, records.summary);
        TextView routeRow = findRow(panel, repair.summary);
        TextView coverageRow = findRow(panel, themed.getString(R.string.norte_panel_partial));
        checkGlyph(destinationRow, R.drawable.ic_vehicle_crime);
        checkGlyph(routeRow, R.drawable.ic_pavement);
        String destinationLabel = themed.getString(R.string.norte_panel_destination);
        String routeLabel = themed.getString(R.string.norte_panel_route);
        checkAccessibility(destinationRow, destinationLabel, records.summary);
        checkAccessibility(routeRow, routeLabel, STREET);
        for (TextView row : new TextView[] {destinationRow, routeRow, coverageRow}) {
            int textHeight = row.getHeight() - row.getCompoundPaddingTop() - row.getCompoundPaddingBottom();
            check(boundsIn(panel, row).bottom <= panel.getHeight() && row.getLayout().getHeight() <= textHeight,
                    "Clipped row at font " + fontScale + " in " + widthDp + "x" + heightDp
                            + ": " + row.getText() + ", text=" + row.getLayout().getHeight() + ", available="
                            + textHeight + ", bottom=" + boundsIn(panel, row).bottom + ", panel=" + panel.getHeight());
        }
        check(boundsIn(panel, destinationRow).top < boundsIn(panel, routeRow).top,
                "Destination must appear before route");
        check(destinationRow.getCurrentTextColor() == themed.getColor(R.color.norte_home_background)
                        && routeRow.getCurrentTextColor() == destinationRow.getCurrentTextColor(),
                "The alert text must be brown");
        check(coverageRow.getCurrentTextColor() == themed.getColor(R.color.norte_panel_muted),
                "The coverage note must use the neutral text color");
        checkBackground(panel, themed.getColor(R.color.norte_home_text));
        check(find(panel, v -> v instanceof Button) == null, "Panel must have no buttons");
        check(find(panel, v -> text(v).equals(destinationLabel) || text(v).equals(routeLabel)) == null
                        && !text(destinationRow).startsWith(destinationLabel + "\n")
                        && !text(routeRow).startsWith(routeLabel + "\n"),
                "Panel must have no visible section headings");

        check(find(panel, View::isClickable) == null, "The alert must let taps reach the offer below");
        String updatedStreet = "Rua do Carmo";
        RoutePavementClient.Result updatedRoute =
                RoutePavementClient.Result.forRoute(false, SOURCE_DATE, Collections.singletonList(updatedStreet));
        panel.renderOffer(records, updatedRoute);
        findRow(panel, records.summary);
        checkAccessibility(findRow(panel, updatedRoute.summary), routeLabel, updatedStreet);
        check(find(panel, v -> text(v).contains(STREET)
                        || text(v).equals(themed.getString(R.string.norte_panel_partial))) == null,
                "A new result on the same offer must replace its previous route and coverage");

        panel.suspendOffer();
        check(panel.getVisibility() == View.GONE, "Old offer must be hidden during reconfirmation");
        panel.renderOffer(pending, null);
        check(panel.getVisibility() == View.GONE, "A pending replacement must not reveal the old alert");
        for (DestinationPresentation marker : new DestinationPresentation[] {
                DestinationPresentation.from(zero, null, ADDRESS, true, true),
                DestinationPresentation.from(null, failed, ADDRESS, true, true)
        }) {
            panel.renderOffer(marker, full);
            checkGlyph(findRow(panel, marker.summary), R.drawable.ic_destination);
            check(find(panel, v -> text(v).contains(records.summary)) == null,
                    "New offer must discard the previous destination result");
            check(find(panel, v -> text(v).contains(updatedRoute.summary)) == null,
                    "New offer must discard the previous route result");
        }

        String error = themed.getString(R.string.norte_panel_read_error);
        panel.showWaiting(error);
        findRow(panel, error);
        layout(panel, width, height);
        checkBounds(panel, params, width, height, fontScale);
        panel.showWaiting("Erro");
        layout(panel, width, height);
        checkBounds(panel, params, width, height, fontScale);
        check(panel.getMeasuredWidth() < Math.min(width, dp(themed, 216)),
                "A short status must shrink to its content");
    }

    private static TextView findRow(View panel, String summary) {
        View row = find(panel, v -> v instanceof TextView && text(v).contains(summary));
        check(row != null, "Missing row for " + summary);
        return (TextView) row;
    }

    private static void checkAccessibility(TextView row, String context, String expected) {
        CharSequence description = row.getContentDescription();
        check(description != null && description.toString().contains(context)
                        && description.toString().contains(expected),
                "TalkBack requires context and complete text for " + context);
    }

    private static void checkGlyph(TextView row, int resource) {
        int alertColor = row.getContext().getColor(R.color.norte_panel_icon);
        Drawable glyph = row.getCompoundDrawablesRelative()[0];
        check(glyph != null, "Missing alert glyph");
        Drawable expected = row.getContext().getDrawable(resource).mutate();
        expected.setTint(alertColor);
        check(render(glyph, 32, 32).sameAs(render(expected, 32, 32)),
                "Alert must use the matching glyph and warning color");
    }

    private static void checkBackground(View panel, int color) {
        Bitmap background = render(panel.getBackground(), panel.getWidth(), panel.getHeight());
        check(background.getPixel(background.getWidth() / 2, background.getHeight() / 2) == color,
                "Panel background must be cream");
    }

    private static Bitmap render(Drawable drawable, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect bounds = new Rect(drawable.getBounds());
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        drawable.setBounds(bounds);
        return bitmap;
    }

    private static void layout(View panel, int width, int height) {
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
    }

    private static void checkBounds(View panel, WindowManager.LayoutParams params,
                                    int width, int height, float fontScale) {
        int widthLimit = Math.min(width - 2 * params.x,
                dp(panel.getContext(), fontScale == 1f ? 216 : 300));
        check(panel.getMeasuredWidth() > 0 && panel.getMeasuredWidth() <= widthLimit,
                "Panel width exceeds the available space at font " + fontScale);
        check(panel.getMeasuredHeight() > 0 && panel.getMeasuredHeight() + params.y <= height / 2,
                "Panel bottom exceeds the midpoint at font " + fontScale);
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
