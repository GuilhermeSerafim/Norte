package br.com.norte.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Read-only overlay. The ride app keeps all touch input, including taps inside this window. */
final class OfferPanelLayout extends LinearLayout {
    private final TextView destinationRow, routeRow, status;
    private int destinationIcon;
    private int maxWidth = Integer.MAX_VALUE;
    private int maxHeight = Integer.MAX_VALUE;

    OfferPanelLayout(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setFocusable(false);
        setPadding(dp(9), dp(4), dp(9), dp(4));
        setBackgroundResource(R.drawable.norte_panel_surface);
        destinationRow = addRow();
        routeRow = addRow();
        routeRow.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_pavement, 0, 0, 0);
        status = addRow();
        status.setTextColor(context.getColor(R.color.norte_panel_muted));
        setVisibility(GONE);
    }

    private TextView addRow() {
        TextView row = new TextView(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setTextColor(getContext().getColor(R.color.norte_home_background));
        row.setTextSize(14);
        row.setIncludeFontPadding(false);
        row.setPadding(0, dp(2), 0, dp(2));
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setCompoundDrawablePadding(dp(6));
        row.setCompoundDrawableTintList(ColorStateList.valueOf(getContext().getColor(R.color.norte_panel_icon)));
        row.setVisibility(GONE);
        addView(row, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    void fitWindow(WindowManager.LayoutParams window, int usableWidth, int usableHeight) {
        window.width = WindowManager.LayoutParams.WRAP_CONTENT;
        window.x = dp(6);
        window.y = dp(6);
        float fontScale = getResources().getConfiguration().fontScale;
        int width = Math.max(1, Math.min(dp(Math.min(300, Math.round(216 * fontScale))),
                usableWidth - 2 * window.x));
        int height = Math.max(1, usableHeight / 2 - window.y);
        if (width != maxWidth || height != maxHeight) {
            maxWidth = width;
            maxHeight = height;
            requestLayout();
        }
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        for (int i = 0; i < getChildCount(); i++) ((TextView) getChildAt(i)).setTextSize(14);
    }

    void showWaiting(String message) {
        destinationRow.setVisibility(GONE);
        routeRow.setVisibility(GONE);
        bind(status, message, 0);
        setVisibility(VISIBLE);
    }

    void suspendOffer() {
        setVisibility(GONE);
    }

    void renderOffer(DestinationPresentation destination, RoutePavementClient.Result pavement) {
        if (destination.hasWarning) {
            int icon = destination.hasVehicleRecords ? R.drawable.ic_vehicle_crime : R.drawable.ic_destination;
            if (destinationIcon != icon) {
                destinationRow.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
                destinationIcon = icon;
            }
        }
        bind(destinationRow, destination.hasWarning ? destination.summary : null, R.string.norte_panel_destination);
        bind(routeRow, pavement != null && pavement.hasRepair ? pavement.summary : null, R.string.norte_panel_route);
        int notice = coverageNotice(destination.unavailable, pavement);
        bind(status, notice == 0 ? null : getResources().getString(notice), 0);
        setVisibility(destinationRow.getVisibility() == VISIBLE || routeRow.getVisibility() == VISIBLE
                || notice != 0 ? VISIBLE : GONE);
    }

    private static int coverageNotice(boolean missingDestination, RoutePavementClient.Result pavement) {
        if (pavement != null && pavement.unavailable) {
            return missingDestination ? R.string.norte_panel_no_coverage : R.string.norte_panel_no_route;
        }
        if (pavement != null && pavement.partialCoverage) {
            return missingDestination ? R.string.norte_panel_partial_no_destination : R.string.norte_panel_partial;
        }
        return missingDestination ? R.string.norte_panel_no_destination : 0;
    }

    private void bind(TextView row, String message, int spokenLabel) {
        if (message == null) {
            row.setVisibility(GONE);
            return;
        }
        if (!TextUtils.equals(row.getText(), message)) {
            int lineBreak = message.indexOf('\n');
            if (row == destinationRow && destinationIcon == R.drawable.ic_vehicle_crime && lineBreak > 0) {
                SpannableString history = new SpannableString(message);
                history.setSpan(new StyleSpan(Typeface.BOLD), 0, lineBreak, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                history.setSpan(new RelativeSizeSpan(0.9f), lineBreak + 1, history.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setText(history);
            } else {
                row.setText(message);
            }
            if (spokenLabel != 0) {
                row.setContentDescription(getResources().getString(spokenLabel) + ". " + message);
            }
        }
        row.setVisibility(VISIBLE);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int height = limit(heightSpec, maxHeight);
        int visibleRows = 0;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() == VISIBLE) visibleRows++;
        }
        if (visibleRows > 0) {
            int rowHeight = (height - getPaddingTop() - getPaddingBottom()) / visibleRows;
            for (int i = 0; i < getChildCount(); i++) {
                TextView row = (TextView) getChildAt(i);
                int padding = Math.max(0, Math.min(dp(2), (rowHeight - row.getLineHeight() - 1) / 2));
                if (row.getPaddingTop() != padding) row.setPadding(0, padding, 0, padding);
                int textHeight = rowHeight - 2 * padding;
                int lines = Math.max(1, Math.min(3, textHeight / row.getLineHeight()));
                if (row.getMaxLines() != lines) row.setMaxLines(lines);
            }
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(limit(widthSpec, maxWidth), MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
    }

    private static int limit(int spec, int cap) {
        return MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED ? cap : Math.min(cap, MeasureSpec.getSize(spec));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
