package br.com.norte.android;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.core.view.OneShotPreDrawListener;
import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;

/** Full-screen brand reveal that hands the same wordmark off to the home header. */
final class HomeOpening {
    private static final float REVEAL_END = 0.64f;
    private final ViewGroup content;
    private final View home;
    private final View header;
    private final FrameLayout stage;
    private final View backdrop;
    private final LottieAnimationView contour;
    private final ImageView wordmark;
    private final int homeAccessibility;
    private final Runnable onFinished;
    private final Runnable begin = this::play;
    private OneShotPreDrawListener beforeDraw;
    private ValueAnimator timeline;

    HomeOpening(ViewGroup content, View home, View header, Runnable onFinished) {
        this.content = content;
        this.onFinished = onFinished;
        this.home = home;
        this.header = header;
        Context context = content.getContext();
        stage = new FrameLayout(context);
        stage.setClickable(true);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        backdrop = new View(context);
        backdrop.setBackgroundColor(context.getColor(R.color.norte_home_background));
        stage.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        int size = Math.min(dp(252), (int) (content.getResources().getDisplayMetrics().widthPixels * 0.75f));
        LottieComposition composition = LottieCompositionFactory.fromRawResSync(context, R.raw.norte_opening).getValue();
        contour = new LottieAnimationView(context);
        if (composition != null) contour.setComposition(composition);
        contour.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(contour, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));

        wordmark = new ImageView(context);
        wordmark.setImageResource(R.drawable.norte_wordmark);
        wordmark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wordmark.setAlpha(0.42f);
        wordmark.setScaleX(0.94f);
        wordmark.setScaleY(0.94f);
        int markWidth = Math.round(size * 0.78f);
        stage.addView(wordmark, new FrameLayout.LayoutParams(markWidth, Math.round(markWidth * 240f / 252f),
                Gravity.CENTER));

        homeAccessibility = home.getImportantForAccessibility();
        home.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        header.setAlpha(0f);
        content.addView(stage, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void startWhenVisible() {
        if (stage.getParent() != content || !stage.hasWindowFocus() || beforeDraw != null || timeline != null) return;
        // Let Android dismiss its starting window with the first draw before advancing the reveal.
        beforeDraw = OneShotPreDrawListener.add(stage, () -> stage.postOnAnimation(begin));
        stage.invalidate();
    }

    private void play() {
        beforeDraw = null;
        if (stage.getParent() != content || !stage.hasWindowFocus()) return;
        if (!ValueAnimator.areAnimatorsEnabled() || header.getWidth() == 0 || wordmark.getWidth() == 0) {
            restoreHome();
            return;
        }
        int[] headerLocation = new int[2];
        int[] stageLocation = new int[2];
        header.getLocationInWindow(headerLocation);
        stage.getLocationInWindow(stageLocation);
        float targetX = headerLocation[0] + header.getWidth() / 2f
                - stageLocation[0] - wordmark.getLeft() - wordmark.getWidth() / 2f;
        float targetY = headerLocation[1] + header.getHeight() / 2f
                - stageLocation[1] - wordmark.getTop() - wordmark.getHeight() / 2f;
        float targetScale = Math.min((float) header.getWidth() / wordmark.getWidth(),
                (float) header.getHeight() / wordmark.getHeight());

        timeline = ValueAnimator.ofFloat(0f, 1f);
        timeline.setDuration(1080);
        timeline.setInterpolator(new LinearInterpolator());
        timeline.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            float reveal = Math.min(1f, progress / REVEAL_END);
            float transition = Math.max(0f, (progress - REVEAL_END) / (1f - REVEAL_END));
            float move = transition * transition * (3f - 2f * transition);
            contour.setProgress(reveal);
            contour.setAlpha(1f - move);
            backdrop.setAlpha(1f - move);
            wordmark.setAlpha(0.42f + 0.58f * reveal);
            float scale = 0.94f + 0.06f * reveal + (targetScale - 1f) * move;
            wordmark.setScaleX(scale);
            wordmark.setScaleY(scale);
            wordmark.setTranslationX(targetX * move);
            wordmark.setTranslationY(targetY * move);
        });
        timeline.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                restoreHome();
            }
        });
        timeline.start();
    }

    void finish() {
        if (timeline != null && timeline.isStarted()) timeline.cancel();
        else restoreHome();
    }

    private void restoreHome() {
        if (stage.getParent() != content) return;
        if (beforeDraw != null) {
            beforeDraw.removeListener();
            beforeDraw = null;
        }
        stage.removeCallbacks(begin);
        header.setAlpha(1f);
        home.setImportantForAccessibility(homeAccessibility);
        content.removeView(stage);
        timeline = null;
        onFinished.run();
    }

    private int dp(int value) {
        return Math.round(value * content.getResources().getDisplayMetrics().density);
    }
}
