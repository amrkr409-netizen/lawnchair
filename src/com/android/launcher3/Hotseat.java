/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications copyright 2022 Lawnchair
 */

package com.android.launcher3;

import static com.android.launcher3.LauncherAnimUtils.VIEW_TRANSLATE_X;
import static com.android.launcher3.util.MultiTranslateDelegate.INDEX_BUBBLE_ADJUSTMENT_ANIM;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewDebug;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.android.launcher3.taskbar.BlurredBitmapDrawable;
import com.hoko.blur.HokoBlur;
import com.patrykmichalik.opto.core.PreferenceExtensionsKt;

import app.lawnchair.hotseat.DisabledHotseat;
import app.lawnchair.hotseat.HotseatMode;
import app.lawnchair.hotseat.LawnchairHotseat;
import app.lawnchair.preferences.PreferenceManager;
import app.lawnchair.preferences2.PreferenceManager2;
import app.lawnchair.theme.drawable.DrawableTokens;

import com.android.launcher3.util.HorizontalInsettableView;
import com.android.launcher3.util.MultiTranslateDelegate;
import com.android.launcher3.views.ActivityContext;
import android.graphics.drawable.Drawable;

/**
 * View class that represents the bottom row of the home screen.
 */
public class Hotseat extends CellLayout implements Insettable {

    // Ratio of empty space, qsb should take up to appear visually centered.
    public static final float QSB_CENTER_FACTOR = .325f;
    private static final int BUBBLE_BAR_ADJUSTMENT_ANIMATION_DURATION_MS = 250;
    private static final float GLASS_SHADOW_MARGIN_DP = 20f;
    private static final float GLASS_SHADOW_DROP_DP = 4f;

    @ViewDebug.ExportedProperty(category = "launcher")
    private boolean mHasVerticalHotseat;
    private Workspace<?> mWorkspace;
    private boolean mSendTouchToWorkspace;

    private final View mQsb;

    PreferenceManager2 preferenceManager2;
    PreferenceManager preferenceManager;

    // Liquid glass dock: an optional rounded, translucent bar drawn behind the dock icons.
    private boolean mLiquidGlassDock;
    private int mGlassWeight = 50;
    private int mGlassPadH = 14;
    private int mGlassPadV = 10;
    private int mGlassRadiusDp = 30;
    private boolean mGlassSquircle;
    private Drawable mGlassDrawable;
    private final Rect mGlassShape = new Rect();
    private final Rect mGlassBounds = new Rect();

    public Hotseat(Context context) {
        this(context, null);
    }

    public Hotseat(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Hotseat(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);

        preferenceManager2 = PreferenceManager2.getInstance(context);
        preferenceManager = PreferenceManager.getInstance(context);
        HotseatMode hotseatMode = PreferenceExtensionsKt.firstBlocking(preferenceManager2.getHotseatMode());
        var hotseatEnabled = PreferenceExtensionsKt.firstBlocking(preferenceManager2.isHotseatEnabled());

        if (!hotseatEnabled) {
            hotseatMode = DisabledHotseat.INSTANCE;
        }

        if (!hotseatMode.isAvailable(context)) {
            // The current hotseat mode is not available,
            // setting the hotseat mode to one that is always available
            hotseatMode = LawnchairHotseat.INSTANCE;
            PreferenceExtensionsKt.setBlocking(preferenceManager2.getHotseatMode(), hotseatMode);
        }
        int layoutId = hotseatMode.getLayoutResourceId();

        mQsb = LayoutInflater.from(context).inflate(layoutId, this, false);
        addView(mQsb);

        setUpBackground();
    }

    private void setUpBackground() {
        mLiquidGlassDock = preferenceManager.getLiquidGlassDock().get();
        if (mLiquidGlassDock) {
            mGlassWeight = preferenceManager.getLiquidGlassWeight().get();
            mGlassPadH = preferenceManager.getLiquidGlassSides().get();
            mGlassPadV = preferenceManager.getLiquidGlassHeight().get();
            mGlassRadiusDp = preferenceManager.getLiquidGlassRadius().get();
            mGlassSquircle = preferenceManager.getLiquidGlassSquircle().get();
            // The glass bar is drawn in dispatchDraw so it can follow the dock icons.
            setBackground(null);
            mGlassDrawable = null;
            invalidate();
            return;
        }
        if(!preferenceManager.getHotseatBG().get()) return;
        
        var bgColor = PreferenceExtensionsKt.firstBlocking(preferenceManager2.getHotseatBackgroundColor());
        var transparency = preferenceManager.getHotseatBGAlpha().get();
        var alphaValue = (transparency * 255) / 100;
        var baseColor = bgColor.getColorPreferenceEntry().getLightColor().invoke(mContext);
        var finalColor = Color.argb(alphaValue, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor));
        int insetHorizontalLeft = preferenceManager.getHotseatBGHorizontalInsetLeft().get();
        int insetHorizontalRight = preferenceManager.getHotseatBGHorizontalInsetRight().get();
        int insetVerticalTop = preferenceManager.getHotseatBGVerticalInsetTop().get();
        int insetVerticalBottom = preferenceManager.getHotseatBGVerticalInsetBottom().get();
        InsetDrawable bg = new InsetDrawable(DrawableTokens.BgCellLayout.resolve(getContext()),
                insetHorizontalLeft, insetVerticalTop, insetHorizontalRight, insetVerticalBottom);
        bg.setTint(finalColor);
        setBackground(bg);
    }

    /**
     * Returns orientation specific cell X given invariant order in the hotseat
     */
    public int getCellXFromOrder(int rank) {
        return mHasVerticalHotseat ? 0 : rank;
    }

    /**
     * Returns orientation specific cell Y given invariant order in the hotseat
     */
    public int getCellYFromOrder(int rank) {
        return mHasVerticalHotseat ? (getCountY() - (rank + 1)) : 0;
    }

    boolean isHasVerticalHotseat() {
        return mHasVerticalHotseat;
    }

    public void resetLayout(boolean hasVerticalHotseat) {
        ActivityContext activityContext = ActivityContext.lookupContext(getContext());
        boolean bubbleBarEnabled = activityContext.isBubbleBarEnabled();
        boolean hasBubbles = activityContext.hasBubbles();
        removeAllViewsInLayout();
        mHasVerticalHotseat = hasVerticalHotseat;
        DeviceProfile dp = mActivity.getDeviceProfile();

        if (bubbleBarEnabled) {
            float adjustedBorderSpace = dp.getHotseatAdjustedBorderSpaceForBubbleBar(getContext());
            if (hasBubbles && Float.compare(adjustedBorderSpace, 0f) != 0) {
                getShortcutsAndWidgets().setTranslationProvider(child -> {
                    int index = getShortcutsAndWidgets().indexOfChild(child);
                    float borderSpaceDelta = adjustedBorderSpace - dp.hotseatBorderSpace;
                    return dp.iconSizePx + index * borderSpaceDelta;
                });
                if (mQsb instanceof HorizontalInsettableView) {
                    HorizontalInsettableView insettableQsb = (HorizontalInsettableView) mQsb;
                    final float insetFraction = (float) dp.iconSizePx / dp.hotseatQsbWidth;
                    // post this to the looper so that QSB has a chance to redraw itself, e.g.
                    // after device rotation
                    mQsb.post(() -> insettableQsb.setHorizontalInsets(insetFraction));
                }
            } else {
                getShortcutsAndWidgets().setTranslationProvider(null);
                if (mQsb instanceof HorizontalInsettableView) {
                    ((HorizontalInsettableView) mQsb).setHorizontalInsets(0);
                }
            }
        }

        resetCellSize(dp);
        if (hasVerticalHotseat) {
            setGridSize(1, dp.numShownHotseatIcons);
        } else {
            setGridSize(dp.numShownHotseatIcons, 1);
        }
    }

    /**
     * Adjust the hotseat icons for the bubble bar.
     *
     * <p>
     * When the bubble bar becomes visible, if needed, this method animates the
     * hotseat icons
     * to reduce the spacing between them and make room for the bubble bar. The QSB
     * width is
     * animated as well to align with the hotseat icons.
     *
     * <p>
     * When the bubble bar goes away, any adjustments that were previously made are
     * reversed.
     */
    public void adjustForBubbleBar(boolean isBubbleBarVisible) {
        DeviceProfile dp = mActivity.getDeviceProfile();
        float adjustedBorderSpace = dp.getHotseatAdjustedBorderSpaceForBubbleBar(getContext());
        if (Float.compare(adjustedBorderSpace, 0f) == 0) {
            return;
        }

        ShortcutAndWidgetContainer icons = getShortcutsAndWidgets();
        AnimatorSet animatorSet = new AnimatorSet();
        float borderSpaceDelta = adjustedBorderSpace - dp.hotseatBorderSpace;

        // update the translation provider for future layout passes of hotseat icons.
        if (isBubbleBarVisible) {
            icons.setTranslationProvider(child -> {
                int index = icons.indexOfChild(child);
                return dp.iconSizePx + index * borderSpaceDelta;
            });
        } else {
            icons.setTranslationProvider(null);
        }

        for (int i = 0; i < icons.getChildCount(); i++) {
            View child = icons.getChildAt(i);
            float tx = isBubbleBarVisible ? dp.iconSizePx + i * borderSpaceDelta : 0;
            if (child instanceof Reorderable) {
                MultiTranslateDelegate mtd = ((Reorderable) child).getTranslateDelegate();
                animatorSet.play(
                        mtd.getTranslationX(INDEX_BUBBLE_ADJUSTMENT_ANIM).animateToValue(tx));
            } else {
                animatorSet.play(ObjectAnimator.ofFloat(child, VIEW_TRANSLATE_X, tx));
            }
        }
        if (mQsb instanceof HorizontalInsettableView) {
            HorizontalInsettableView horizontalInsettableQsb = (HorizontalInsettableView) mQsb;
            ValueAnimator qsbAnimator = ValueAnimator.ofFloat(0f, 1f);
            qsbAnimator.addUpdateListener(animation -> {
                float fraction = qsbAnimator.getAnimatedFraction();
                float insetFraction = isBubbleBarVisible
                        ? (float) dp.iconSizePx * fraction / dp.hotseatQsbWidth
                        : (float) dp.iconSizePx * (1 - fraction) / dp.hotseatQsbWidth;
                horizontalInsettableQsb.setHorizontalInsets(insetFraction);
            });
            animatorSet.play(qsbAnimator);
        }
        animatorSet.setDuration(BUBBLE_BAR_ADJUSTMENT_ANIMATION_DURATION_MS).start();
    }

    @Override
    public void setInsets(Rect insets) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        DeviceProfile grid = mActivity.getDeviceProfile();

        if (grid.isVerticalBarLayout()) {
            mQsb.setVisibility(View.GONE);
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            if (grid.isSeascape()) {
                lp.gravity = Gravity.LEFT;
                lp.width = grid.hotseatBarSizePx + insets.left;
            } else {
                lp.gravity = Gravity.RIGHT;
                lp.width = grid.hotseatBarSizePx + insets.right;
            }
        } else {
            mQsb.setVisibility(View.VISIBLE);
            lp.gravity = Gravity.BOTTOM;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = grid.hotseatBarSizePx;
            lp.topMargin = grid.hotseatBarBottomSpacePx;
        }

        Rect padding = grid.getHotseatLayoutPadding(getContext());
        setPadding(padding.left, padding.top, padding.right, padding.bottom);
        setLayoutParams(lp);
        InsettableFrameLayout.dispatchInsets(this, insets);
    }

    public void setWorkspace(Workspace<?> w) {
        mWorkspace = w;
        setCellLayoutContainer(w);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        // We allow horizontal workspace scrolling from within the Hotseat. We do this
        // by delegating
        // touch intercept the Workspace, and if it intercepts, delegating touch to the
        // Workspace
        // for the remainder of the this input stream.
        int yThreshold = getMeasuredHeight() - getPaddingBottom();
        if (mWorkspace != null && ev.getY() <= yThreshold) {
            mSendTouchToWorkspace = mWorkspace.onInterceptTouchEvent(ev);
            return mSendTouchToWorkspace;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // See comment in #onInterceptTouchEvent
        if (mSendTouchToWorkspace) {
            final int action = event.getAction();
            switch (action & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mSendTouchToWorkspace = false;
            }
            return mWorkspace.onTouchEvent(event);
        }
        // Always let touch follow through to Workspace.
        return false;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        DeviceProfile dp = mActivity.getDeviceProfile();

        int width = getShortcutsAndWidgets().getMeasuredWidth();
        mQsb.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp.hotseatQsbHeight, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);

        int qsbMeasuredWidth = mQsb.getMeasuredWidth();
        int left;
        DeviceProfile dp = mActivity.getDeviceProfile();
        if (dp.isQsbInline) {
            int qsbSpace = dp.hotseatBorderSpace;
            left = Utilities.isRtl(getResources()) ? r - getPaddingRight() + qsbSpace
                    : l + getPaddingLeft() - qsbMeasuredWidth - qsbSpace;
        } else {
            left = (r - l - qsbMeasuredWidth) / 2;
        }
        int right = left + qsbMeasuredWidth;

        int bottom = b - t - dp.getQsbOffsetY();
        int top = bottom - dp.hotseatQsbHeight;
        mQsb.layout(left, top, right, bottom);

        updateLiquidGlassDock();
    }

    /**
     * Rebuilds the liquid glass bar so it hugs the icons currently pinned in the dock. A dock cell
     * is taller and wider than the icon inside it, so the bar is sized from the icon plus the
     * configured padding, not from the cell bounds.
     */
    private void updateLiquidGlassDock() {
        if (!mLiquidGlassDock) {
            mGlassDrawable = null;
            return;
        }
        ShortcutAndWidgetContainer icons = getShortcutsAndWidgets();
        if (icons == null || icons.getChildCount() == 0) {
            mGlassDrawable = null;
            invalidate();
            return;
        }
        int firstCenterX = Integer.MAX_VALUE;
        int lastCenterX = Integer.MIN_VALUE;
        int cellTop = Integer.MAX_VALUE;
        int cellBottom = Integer.MIN_VALUE;
        int iconSize = 0;
        int visible = 0;
        for (int i = 0; i < icons.getChildCount(); i++) {
            View child = icons.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            visible++;
            int centerX = (child.getLeft() + child.getRight()) / 2;
            firstCenterX = Math.min(firstCenterX, centerX);
            lastCenterX = Math.max(lastCenterX, centerX);
            cellTop = Math.min(cellTop, child.getTop());
            cellBottom = Math.max(cellBottom, child.getBottom());
            iconSize = Math.max(iconSize, iconSizeOf(child));
        }
        if (visible == 0 || lastCenterX < firstCenterX || cellBottom <= cellTop) {
            mGlassDrawable = null;
            invalidate();
            return;
        }
        if (iconSize <= 0) {
            iconSize = mActivity.getDeviceProfile().iconSizePx;
        }
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(mGlassPadH * density);
        int padV = Math.round(mGlassPadV * density);
        int centerY = icons.getTop() + (cellTop + cellBottom) / 2;
        int half = iconSize / 2;
        Rect shape = new Rect(
                icons.getLeft() + firstCenterX - half - padH,
                centerY - half - padV,
                icons.getLeft() + lastCenterX + half + padH,
                centerY + half + padV);
        shape.left = Math.max(shape.left, 0);
        shape.top = Math.max(shape.top, 0);
        shape.right = Math.min(shape.right, getWidth());
        shape.bottom = Math.min(shape.bottom, getHeight());
        if (shape.width() <= 0 || shape.height() <= 0) {
            mGlassDrawable = null;
            invalidate();
            return;
        }
        if (mGlassDrawable != null && shape.equals(mGlassShape)) {
            return;
        }
        mGlassShape.set(shape);
        int margin = Math.round(GLASS_SHADOW_MARGIN_DP * density);
        int drop = Math.round(GLASS_SHADOW_DROP_DP * density);
        mGlassBounds.set(shape.left - margin, shape.top - margin,
                shape.right + margin, shape.bottom + margin + drop);
        mGlassDrawable = buildLiquidGlassDrawable(shape);
        invalidate();
    }

    /**
     * The size of the icon a dock cell holds, or 0 when the cell is not an icon we can measure.
     */
    private static int iconSizeOf(View child) {
        if (child instanceof BubbleTextView) {
            Drawable icon = ((BubbleTextView) child).getIcon();
            if (icon != null && icon.getIntrinsicWidth() > 0) {
                return icon.getIntrinsicWidth();
            }
        }
        return 0;
    }

    /**
     * Paints the bar out of layers so it reads as glass over any wallpaper. On a dark wallpaper
     * there is nothing behind the bar worth showing, so the light is built into the glass itself:
     * a cool white body, a diagonal specular streak, a lit inner bevel on the top and upper sides
     * with a dark one along the bottom, a top sheen, and a soft shadow that lifts it off the page.
     */
    private Drawable buildLiquidGlassDrawable(Rect shapeRect) {
        Context context = getContext();
        float density = getResources().getDisplayMetrics().density;
        int width = shapeRect.width();
        int height = shapeRect.height();
        float radius = mGlassRadiusDp * density;
        int margin = Math.round(GLASS_SHADOW_MARGIN_DP * density);
        int drop = Math.round(GLASS_SHADOW_DROP_DP * density);

        Bitmap glass = Bitmap.createBitmap(width + margin * 2, height + margin * 2 + drop,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(glass);
        RectF shape = new RectF(margin, margin, margin + width, margin + height);
        Path rounded = glassPath(shape, radius, mGlassSquircle);

        // Soft shadow all round, nudged down a little so the bar sits above the wallpaper.
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(Color.BLACK);
        shadow.setShadowLayer(16f * density, 0f, 3f * density, Color.argb(150, 0, 0, 0));
        canvas.drawPath(rounded, shadow);
        // Punch the middle back out: only the soft shadow ring should stay under the glass,
        // otherwise the opaque fill darkens every translucent layer above it.
        Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        canvas.drawPath(rounded, clear);

        int weight = Math.max(0, Math.min(100, mGlassWeight));

        canvas.save();
        canvas.clipPath(rounded);

        Bitmap behind = blurredWallpaperCrop(context, shapeRect, width, height);
        if (behind != null) {
            canvas.drawBitmap(behind, margin, margin, null);
            behind.recycle();
        } else {
            Paint frost = new Paint();
            frost.setShader(new LinearGradient(0, shape.top, 0, shape.bottom,
                    Color.argb(34, 226, 236, 255), Color.argb(12, 226, 236, 255),
                    Shader.TileMode.CLAMP));
            canvas.drawRect(shape, frost);
        }

        // Body: a cool white rather than a neutral grey, so it never goes flat and dead.
        Paint base = new Paint();
        base.setColor(Color.argb(weight * 72 / 100, 233, 241, 255));
        canvas.drawRect(shape, base);

        // Top sheen: a wash that falls away by just under half the height.
        Paint sheen = new Paint();
        sheen.setShader(new LinearGradient(0, shape.top, 0, shape.top + height * 0.45f,
                Color.argb(weight * 112 / 100, 255, 255, 255), Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP));
        canvas.drawRect(shape, sheen);

        // Specular streak: a reflection entering at the top-left corner and gone before it
        // reaches the far corner, which is what makes the surface read as a lens.
        Paint streak = new Paint();
        streak.setShader(new LinearGradient(shape.left, shape.top, shape.right, shape.bottom,
                new int[]{
                        Color.argb(Math.min(255, 110 + weight), 255, 255, 255),
                        Color.argb(Math.min(255, 80 + weight * 3 / 4), 255, 255, 255),
                        Color.argb(0, 255, 255, 255),
                        Color.argb(Math.min(255, 22 + weight / 2), 255, 255, 255)},
                new float[]{0f, 0.18f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(shape, streak);

        // Inner shadow along the bottom, so the surface has depth under the icons.
        Paint innerBottom = new Paint();
        innerBottom.setShader(new LinearGradient(0, shape.bottom - height * 0.28f, 0, shape.bottom,
                Color.argb(0, 0, 0, 0), Color.argb(64, 0, 0, 0), Shader.TileMode.CLAMP));
        canvas.drawRect(shape, innerBottom);
        canvas.restore();

        // Inner bevel: lit edge just inside the top and upper sides, dark edge inside the bottom,
        // so the bar reads as a raised surface with thickness.
        float bevel = 1.5f * density;
        RectF inner = new RectF(shape);
        inner.inset(bevel / 2f, bevel / 2f);
        Path bevelPath = glassPath(inner, Math.max(0f, radius - bevel / 2f), mGlassSquircle);
        Paint bevelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bevelPaint.setStyle(Paint.Style.STROKE);
        bevelPaint.setStrokeWidth(bevel);
        bevelPaint.setShader(new LinearGradient(0, shape.top, 0, shape.bottom,
                new int[]{
                        Color.argb(195, 255, 255, 255),
                        Color.argb(75, 255, 255, 255),
                        Color.argb(0, 0, 0, 0),
                        Color.argb(45, 0, 0, 0),
                        Color.argb(135, 0, 0, 0)},
                new float[]{0f, 0.22f, 0.5f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(bevelPath, bevelPaint);

        // Outer rim, brightest along the top edge.
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * density);
        rim.setShader(new LinearGradient(0, shape.top, 0, shape.bottom,
                new int[]{
                        Color.argb(235, 255, 255, 255),
                        Color.argb(150, 255, 255, 255),
                        Color.argb(70, 255, 255, 255)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(rounded, rim);

        return new BitmapDrawable(getResources(), glass);
    }

    /**
     * The outline of the bar. Rounded corners are quarter-circle cubics; the squircle variant
     * flattens the shoulder of each corner, which is what makes it read as a squircle.
     */
    private static Path glassPath(RectF rect, float radius, boolean squircle) {
        float maxRadius = Math.min(rect.width(), rect.height()) / 2f;
        float rad = Math.max(0f, Math.min(radius, maxRadius));
        Path path = new Path();
        if (rad <= 0f) {
            path.addRect(rect, Path.Direction.CW);
            return path;
        }
        float k = (squircle ? 0.78f : 0.5523f) * rad;
        path.moveTo(rect.left + rad, rect.top);
        path.lineTo(rect.right - rad, rect.top);
        path.cubicTo(rect.right - rad + k, rect.top, rect.right, rect.top + rad - k,
                rect.right, rect.top + rad);
        path.lineTo(rect.right, rect.bottom - rad);
        path.cubicTo(rect.right, rect.bottom - rad + k, rect.right - rad + k, rect.bottom,
                rect.right - rad, rect.bottom);
        path.lineTo(rect.left + rad, rect.bottom);
        path.cubicTo(rect.left + rad - k, rect.bottom, rect.left, rect.bottom - rad + k,
                rect.left, rect.bottom - rad);
        path.lineTo(rect.left, rect.top + rad);
        path.cubicTo(rect.left, rect.top + rad - k, rect.left + rad - k, rect.top,
                rect.left + rad, rect.top);
        path.close();
        return path;
    }

    /**
     * The wallpaper directly behind the bar, blurred by downscaling and scaling back up. Returns
     * null when there is nothing usable to show, so the caller falls back to a plain frost.
     */
    private Bitmap blurredWallpaperCrop(Context context, Rect shapeRect, int width, int height) {
        try {
            Drawable wallpaper = WallpaperManager.getInstance(context).getDrawable();
            View root = getRootView();
            if (wallpaper == null || root == null || root.getWidth() <= 0
                    || root.getHeight() <= 0) {
                return null;
            }
            Bitmap raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas rawCanvas = new Canvas(raw);
            int[] location = new int[2];
            getLocationInWindow(location);
            wallpaper.setBounds(0, 0, root.getWidth(), root.getHeight());
            rawCanvas.translate(-(location[0] + shapeRect.left), -(location[1] + shapeRect.top));
            wallpaper.draw(rawCanvas);

            Bitmap small = Bitmap.createScaledBitmap(raw, Math.max(1, width / 12),
                    Math.max(1, height / 12), true);
            Bitmap blurred = Bitmap.createScaledBitmap(small, width, height, true);
            raw.recycle();
            small.recycle();
            if (blurred == null) return null;
            if (averageLuma(blurred) < 12) {
                blurred.recycle();
                return null;
            }
            return blurred;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int averageLuma(Bitmap bitmap) {
        int sampleWidth = Math.max(1, bitmap.getWidth() / 8);
        int sampleHeight = Math.max(1, bitmap.getHeight() / 8);
        Bitmap sample = Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true);
        if (sample == null) return 0;
        long total = 0;
        for (int y = 0; y < sampleHeight; y++) {
            for (int x = 0; x < sampleWidth; x++) {
                int color = sample.getPixel(x, y);
                total += (Color.red(color) * 3 + Color.green(color) * 4 + Color.blue(color)) / 8;
            }
        }
        sample.recycle();
        return (int) (total / (sampleWidth * sampleHeight));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mLiquidGlassDock && mGlassDrawable != null) {
            mGlassDrawable.setBounds(mGlassBounds);
            mGlassDrawable.draw(canvas);
        }
        super.dispatchDraw(canvas);
    }

    /**
     * Sets the alpha value of just our ShortcutAndWidgetContainer.
     */
    public void setIconsAlpha(float alpha) {
        getShortcutsAndWidgets().setAlpha(alpha);
    }

    /**
     * Sets the alpha value of just our QSB.
     */
    public void setQsbAlpha(float alpha) {
        mQsb.setAlpha(alpha);
    }

    public float getIconsAlpha() {
        return getShortcutsAndWidgets().getAlpha();
    }

    /**
     * Returns the QSB inside hotseat
     */
    public View getQsb() {
        return mQsb;
    }

}
