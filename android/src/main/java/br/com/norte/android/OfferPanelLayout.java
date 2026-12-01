package br.com.norte.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Reserves room for the actions before measuring the scrollable offer content. */
final class OfferPanelLayout extends ViewGroup {
    private final ScrollView body;
    private final LinearLayout actions;
    private final TextView status, destinationRow, routeRow, detailBody;
    private final Button details, stop;
    private final ColorStateList ivory, amber;
    private int maxHeight;
    private long offerToken = -1;
    private boolean expanded;
    private DestinationPresentation destination;
    private String routeSummary;
    private RoutePavementClient.Result pavement;

    OfferPanelLayout(Context context, Runnable onStop) {
        super(context);
        ivory = ColorStateList.valueOf(context.getColor(R.color.norte_ivory));
        amber = ColorStateList.valueOf(context.getColor(R.color.norte_amber));
        setBackgroundColor(context.getColor(R.color.norte_ink));

        body = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        body.addView(content, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        status = row(content, 0);
        destinationRow = row(content, R.drawable.ic_destination);
        routeRow = row(content, R.drawable.ic_pavement);
        detailBody = row(content, 0);

        actions = new LinearLayout(context);
        addView(actions, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        details = action(R.string.norte_panel_details, 3);
        details.setOnClickListener(view -> {
            expanded = !expanded;
            body.scrollTo(0, 0);
            render();
        });
        stop = action(R.string.norte_panel_stop, 2);
        stop.setOnClickListener(view -> onStop.run());
        refreshDimensions();
        showWaiting(context.getString(R.string.norte_panel_waiting));
    }

    void fitWindow(WindowManager.LayoutParams window, int usableWidth, int usableHeight) {
        window.width = Math.max(1, Math.min(dp(235), usableWidth));
        window.y = dp(8);
        int heightLimit = Math.max(1, usableHeight / 2 - window.y);
        if (maxHeight == heightLimit) return;
        maxHeight = heightLimit;
        requestLayout();
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        refreshDimensions();
    }

    private void refreshDimensions() {
        setPadding(dp(8), dp(4), dp(8), dp(4));
        status.setTextSize(14);
        destinationRow.setTextSize(15);
        routeRow.setTextSize(14);
        detailBody.setTextSize(14);
        for (TextView row : new TextView[] {status, destinationRow, routeRow, detailBody}) {
            row.setPadding(0, dp(4), dp(4), dp(4));
            row.setCompoundDrawablePadding(dp(6));
        }
        for (Button button : new Button[] {details, stop}) {
            button.setTextSize(14);
            button.setMinimumHeight(dp(48));
            button.setMinimumWidth(dp(48));
            button.setPadding(dp(4), dp(4), dp(4), dp(4));
        }
    }

    void showWaiting(String message) {
        status.setText(message);
        status.setVisibility(VISIBLE);
        destinationRow.setVisibility(GONE);
        routeRow.setVisibility(GONE);
        detailBody.setVisibility(GONE);
        details.setVisibility(GONE);
        body.scrollTo(0, 0);
    }

    void clearOffer() {
        if (offerToken < 0) return;
        offerToken = -1;
        expanded = false;
        destination = null;
        routeSummary = null;
        pavement = null;
        routeRow.setText(null);
        destinationRow.setText(null);
        detailBody.setText(null);
    }

    void suspendOffer() {
        if (destinationRow.getVisibility() == VISIBLE) destinationRow.setVisibility(INVISIBLE);
        if (routeRow.getVisibility() == VISIBLE) routeRow.setVisibility(INVISIBLE);
        if (detailBody.getVisibility() == VISIBLE) detailBody.setVisibility(INVISIBLE);
        if (details.getVisibility() == VISIBLE) details.setVisibility(INVISIBLE);
    }

    void renderOffer(long token, DestinationPresentation nextDestination, String nextRouteSummary,
                     RoutePavementClient.Result nextPavement) {
        if (offerToken != token) {
            offerToken = token;
            expanded = false;
            body.scrollTo(0, 0);
        }
        destination = nextDestination;
        routeSummary = nextRouteSummary;
        pavement = nextPavement;
        render();
    }

    private void render() {
        status.setVisibility(GONE);
        destinationRow.setVisibility(expanded ? GONE : VISIBLE);
        routeRow.setVisibility(expanded ? GONE : VISIBLE);
        detailBody.setVisibility(expanded ? VISIBLE : GONE);
        details.setVisibility(VISIBLE);
        setText(details, getContext().getText(expanded ? R.string.norte_panel_collapse : R.string.norte_panel_details));

        if (expanded) {
            SpannableStringBuilder sections = new SpannableStringBuilder();
            appendSection(sections, R.string.norte_panel_near_destination, destination.detail);
            sections.append("\n\n");
            appendSection(sections, R.string.norte_panel_estimated_route, pavement == null ? routeSummary : pavement.detail);
            setText(detailBody, sections);
        } else {
            if (detailBody.length() > 0) detailBody.setText(null);
            renderRow(destinationRow, R.string.norte_panel_destination, destination.summary, destination.hasWarning);
            renderRow(routeRow, R.string.norte_panel_route, routeSummary, pavement != null && pavement.hasRepair);
        }
    }

    private void renderRow(TextView row, int title, String summary, boolean warning) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        appendSection(text, title, summary);
        setText(row, text);
        ColorStateList color = warning ? amber : ivory;
        if (row.getTextColors() != color || row.getCompoundDrawableTintList() != color) {
            row.setTextColor(color);
            row.setCompoundDrawableTintList(color);
        }
    }

    private void appendSection(SpannableStringBuilder text, int title, String copy) {
        text.append(getContext().getString(title), new StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append('\n').append(copy);
    }

    private static void setText(TextView row, CharSequence text) {
        if (!TextUtils.equals(row.getText(), text)) row.setText(text);
    }

    private TextView row(LinearLayout content, int icon) {
        TextView row = new TextView(getContext());
        row.setTextColor(ivory);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        content.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    private Button action(int label, int weight) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(getContext().getColor(R.color.norte_ink));
        button.setBackgroundTintList(ivory);
        button.setGravity(Gravity.CENTER);
        actions.addView(button, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, weight));
        return button;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = maxHeight;
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            height = Math.min(height, MeasureSpec.getSize(heightSpec));
        }

        int horizontalPadding = getPaddingLeft() + getPaddingRight();
        int verticalPadding = getPaddingTop() + getPaddingBottom();
        int innerWidth = MeasureSpec.makeMeasureSpec(Math.max(0, width - horizontalPadding), MeasureSpec.EXACTLY);
        actions.measure(innerWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int bodyLimit = Math.max(0, height - verticalPadding - actions.getMeasuredHeight());
        body.measure(innerWidth, MeasureSpec.makeMeasureSpec(bodyLimit, MeasureSpec.AT_MOST));
        setMeasuredDimension(width, resolveSize(Math.min(height,
                verticalPadding + actions.getMeasuredHeight() + body.getMeasuredHeight()), heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int start = getPaddingLeft();
        int end = right - left - getPaddingRight();
        int bodyTop = getPaddingTop();
        int bodyBottom = bodyTop + body.getMeasuredHeight();
        body.layout(start, bodyTop, end, bodyBottom);
        actions.layout(start, bodyBottom, end, bodyBottom + actions.getMeasuredHeight());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
