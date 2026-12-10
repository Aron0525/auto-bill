package com.aron.autobill.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.Locale;

/** 自绘图表：环形图 + 折线图（零第三方依赖） */
public class Charts {

    /** 环形图的一个扇区 */
    public static class Segment {
        public final int color;
        public final float ratio;   // 0~1
        /** 类别名（饼图扇区上标注） */
        public final String label;
        /** 金额文本（饼图扇区上标注，如 "¥188.50"） */
        public final String amount;
        public Segment(int color, float ratio) {
            this(color, ratio, null, null);
        }
        public Segment(int color, float ratio, String label, String amount) {
            this.color = color;
            this.ratio = ratio;
            this.label = label;
            this.amount = amount;
        }
    }

    /** 环形图（分类构成） */
    public static class DonutView extends View {
        private List<Segment> segments;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float strokePx;
        private int emptyColor = 0xFFEDF1F7;

        public DonutView(Context c, float strokeDp) {
            super(c);
            strokePx = Ui.dp(c, strokeDp);
        }

        public void setSegments(List<Segment> segs) {
            segments = segs;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float size = Math.min(w, h) - strokePx - Ui.dp(getContext(), 8);
            RectF rect = new RectF((w - size) / 2, (h - size) / 2,
                    (w + size) / 2, (h + size) / 2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokePx);
            paint.setStrokeCap(Paint.Cap.BUTT);

            if (segments == null || segments.isEmpty()) {
                paint.setColor(emptyColor);
                canvas.drawArc(rect, 0, 360, false, paint);
                return;
            }
            float start = -90f;
            for (Segment s : segments) {
                float sweep = Math.max(0.5f, s.ratio * 360f);
                paint.setColor(s.color);
                canvas.drawArc(rect, start, sweep, false, paint);
                start += sweep;
            }
        }
    }

    /** 实心饼图（分类占比，扇区上标注类别 / 金额 / 百分比；点击任意扇区回调详情） */
    public static class PieView extends View {
        /** 扇区点击回调：index 对应 setSegments 列表的下标，小扇区同样可点 */
        public interface OnSegmentClickListener {
            void onSegmentClick(int index);
        }

        private List<Segment> segments;
        private OnSegmentClickListener clickListener;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gap = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float gapPx;
        private int labelColor = 0xFFFFFFFF;
        // 绘制时记下的几何信息，点击命中要用
        private float pieCx, pieCy, pieRadius, pieTotal;

        public PieView(Context c) {
            super(c);
            gapPx = Ui.dp(c, 1.5f);
            gap.setStyle(Paint.Style.STROKE);
            gap.setStrokeWidth(gapPx);
            gap.setColor(0xFFFFFFFF);
        }

        public void setSegments(List<Segment> segs) {
            segments = segs;
            invalidate();
        }

        public void setOnSegmentClickListener(OnSegmentClickListener l) {
            clickListener = l;
            setClickable(l != null);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP
                    && clickListener != null && segments != null && !segments.isEmpty()) {
                int idx = segmentAt(ev.getX(), ev.getY());
                if (idx >= 0) {
                    performClick();
                    clickListener.onSegmentClick(idx);
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        /** 命中测试：点落在饼面内则返回扇区下标，否则 -1。角度判定不依赖扇区大小，1% 的块也点得到 */
        private int segmentAt(float x, float y) {
            float dx = x - pieCx, dy = y - pieCy;
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist > pieRadius) return -1;
            float total = pieTotal;
            if (total <= 0) return -1;
            float deg = (float) Math.toDegrees(Math.atan2(dy, dx)) + 90f;   // 与绘制起点 -90° 对齐
            if (deg < 0) deg += 360f;
            float acc = 0;
            for (int i = 0; i < segments.size(); i++) {
                acc += Math.max(0.5f, segments.get(i).ratio / total * 360f);
                if (deg < acc) return i;
            }
            return segments.size() - 1;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float size = Math.min(w, h) - Ui.dp(getContext(), 12);
            RectF rect = new RectF((w - size) / 2, (h - size) / 2,
                    (w + size) / 2, (h + size) / 2);
            fill.setStyle(Paint.Style.FILL);

            if (segments == null || segments.isEmpty()) {
                fill.setColor(0xFFEDF1F7);
                canvas.drawArc(rect, 0, 360, true, fill);
                return;
            }

            float total = 0;
            for (Segment s : segments) total += s.ratio;
            float start = -90f;
            float cx = rect.centerX(), cy = rect.centerY();
            float radius = size / 2;
            // 记下几何信息，点击命中测试（segmentAt）要用
            pieCx = cx;
            pieCy = cy;
            pieRadius = radius;
            pieTotal = total;
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(labelColor);

            for (Segment s : segments) {
                float sweep = total > 0 ? s.ratio / total * 360f : 0;
                if (sweep <= 0) continue;
                fill.setColor(s.color);
                canvas.drawArc(rect, start, sweep, true, fill);
                // 扇区颜色深浅不一，白字在琥珀/青/粉这类浅色上几乎看不清。
                // 按相对亮度选黑或白，保证每一块的标注都读得出来。
                text.setColor(contrastOn(s.color));

                int pct = total > 0 ? Math.round(s.ratio / total * 100) : 0;
                double mid = Math.toRadians(start + sweep / 2);
                float lx = cx + (float) Math.cos(mid) * radius * 0.62f;
                float ly = cy + (float) Math.sin(mid) * radius * 0.62f;

                if (sweep >= 44f) {
                    // 大扇区：类别 / 金额 / 百分比 三行
                    float lineH = Ui.dp(getContext(), 13);
                    text.setTextSize(Ui.dp(getContext(), 11));
                    text.setFakeBoldText(true);
                    if (s.label != null && !s.label.isEmpty()) {
                        canvas.drawText(s.label, lx, ly - lineH, text);
                    }
                    text.setFakeBoldText(false);
                    text.setTextSize(Ui.dp(getContext(), 10));
                    if (s.amount != null && !s.amount.isEmpty()) {
                        canvas.drawText(s.amount, lx, ly, text);
                    }
                    text.setTextSize(Ui.dp(getContext(), 11));
                    text.setFakeBoldText(true);
                    canvas.drawText(pct + "%", lx, ly + lineH, text);
                    text.setFakeBoldText(false);
                } else if (sweep > 18f) {
                    // 中扇区：类别 + 百分比两行
                    text.setTextSize(Ui.dp(getContext(), 10));
                    if (s.label != null && !s.label.isEmpty()) {
                        canvas.drawText(s.label, lx, ly - Ui.dp(getContext(), 6), text);
                    }
                    text.setTextSize(Ui.dp(getContext(), 11));
                    canvas.drawText(pct + "%", lx, ly + Ui.dp(getContext(), 7), text);
                } else if (sweep > 7f) {
                    // 小扇区：只放百分比
                    text.setTextSize(Ui.dp(getContext(), 9));
                    canvas.drawText(pct + "%", lx, ly + Ui.dp(getContext(), 3), text);
                }

                // 扇区白色分隔
                canvas.drawArc(rect, start, sweep, true, gap);
                start += sweep;
            }
        }

        /** 在给定底色上用黑字还是白字。亮度取 Rec.601 加权，阈值 170 是浅色系的分界 */
        static int contrastOn(int color) {
            int r = (color >> 16) & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = color & 0xFF;
            int lum = (r * 299 + g * 587 + b * 114) / 1000;
            return lum > 170 ? 0xFF1A1A1A : 0xFFFFFFFF;
        }
    }

    /** 折线图（趋势）：平滑曲线 + 纵轴金额刻度 + 参照线 + 点击任一点显示金额 */
    public static class LineChartView extends View {
        private float[] values;      // 各点金额（元）
        private String[] labels;     // X 轴标签
        private String[] tips;       // 每个点的完整说明（点击气泡文字）
        private int lineColor = 0xFF2E7CF6;
        private int labelColor = 0xFF8A93A6;
        private int gridColor = 0xFFEDF1F7;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint refPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint refTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float labelPx;
        private int touchedIndex = -1;   // 当前选中点
        private int labelStep = 2;       // X 轴标签显示步长
        private float[] xs, ys;          // 各点屏幕坐标（点击命中和气泡定位用）
        /** 参照线（对比基准，如日均/月均）：值（元）与右侧标签 */
        private float refValue = -1f;
        private String refLabel;

        public LineChartView(Context c) {
            super(c);
            labelPx = Ui.dp(c, 10);
            textPaint.setTextSize(labelPx);
            textPaint.setTextAlign(Paint.Align.CENTER);
            bubblePaint.setColor(0xF0222222);
            bubbleTextPaint.setColor(0xFFFFFFFF);
            bubbleTextPaint.setTextSize(Ui.dp(c, 11));
            bubbleTextPaint.setTextAlign(Paint.Align.CENTER);
            refPaint.setStyle(Paint.Style.STROKE);
            refPaint.setStrokeWidth(Ui.dp(c, 1f));
            refPaint.setColor(0xFFFF9F43);
            refPaint.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{Ui.dp(c, 5), Ui.dp(c, 4)}, 0));
            refTextPaint.setTextSize(Ui.dp(c, 9));
            refTextPaint.setTextAlign(Paint.Align.RIGHT);
            refTextPaint.setColor(0xFFFF9F43);
            setClickable(true);
        }

        public void setData(float[] values, String[] labels, int touchedIndex) {
            setData(values, labels, touchedIndex, 2, null);
        }

        public void setData(float[] values, String[] labels, int touchedIndex, int labelStep) {
            setData(values, labels, touchedIndex, labelStep, null);
        }

        /** tips：每个点的气泡文字；传 null 则自动显示「x 元」 */
        public void setData(float[] values, String[] labels, int touchedIndex, int labelStep,
                            String[] tips) {
            this.values = values;
            this.labels = labels;
            this.tips = tips;
            this.touchedIndex = touchedIndex;
            this.labelStep = Math.max(1, labelStep);
            invalidate();
        }

        /**
         * 对比参照线（横向虚线，如「日均 88」）。
         * 值为 0 或负数时不画。
         */
        public void setRefLine(float value, String label) {
            this.refValue = value;
            this.refLabel = label;
            invalidate();
        }

        /** 点到最近的数据点：命中范围不小于半格宽，手指粗也选得中 */
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (values == null || values.length == 0 || xs == null) return super.onTouchEvent(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE: {
                    int nearest = nearestIndex(ev.getX());
                    if (nearest >= 0 && nearest != touchedIndex) {
                        touchedIndex = nearest;
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    performClick();
                    return true;
                default:
                    break;
            }
            return super.onTouchEvent(ev);
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        private int nearestIndex(float x) {
            if (xs == null || xs.length == 0) return -1;
            int best = 0;
            float bestD = Math.abs(x - xs[0]);
            for (int i = 1; i < xs.length; i++) {
                float d = Math.abs(x - xs[i]);
                if (d < bestD) { bestD = d; best = i; }
            }
            float limit = xs.length > 1
                    ? Math.max(Ui.dp(getContext(), 22), (xs[1] - xs[0]) * 0.75f)
                    : Ui.dp(getContext(), 60);
            return bestD <= limit ? best : -1;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (values == null || values.length == 0) return;
            float w = getWidth(), h = getHeight();
            // 左侧留出纵轴刻度文字的宽度，刻度不再压在曲线上
            float padL = Ui.dp(getContext(), 40);
            float padR = Ui.dp(getContext(), 6);
            float padB = Ui.dp(getContext(), 22);
            float padT = Ui.dp(getContext(), 12);
            float chartW = w - padL - padR;
            float chartH = h - padB - padT;

            // 纵轴基准恒为 0：曲线永远画在基线上方，不下负轴。
            // 顶部留白定在 1/5~1/6：按 1/5.5 的目标留白在 2~6 段刻度里挑
            // 「整刻度 × 段数」的组合。旧版固定 3 段、刻度阶梯只有 1/2/2.5/5，
            // 遇到 188 这类数字刻度会跳档（50→100），上方空出四成；
            // 放宽刻度阶梯并让段数自适应后，留白稳定贴着目标区间。
            float rawMax = 0;
            for (float v : values) if (v > rawMax) rawMax = v;
            if (refValue > rawMax) rawMax = refValue;   // 参照线同样不能出界
            if (rawMax <= 0) rawMax = 1;   // 全 0 时给最小刻度，避免除零
            float step = niceStep(rawMax * 1.2f / 3f), max = step * 3f;
            int segs = 3;
            float bestScore = Float.MAX_VALUE;
            for (int n = 2; n <= 6; n++) {
                float candStep = niceStep(rawMax * 1.2f / n);
                float candMax = candStep * n;
                float head = 1f - rawMax / candMax;      // 顶部留白占比
                boolean zone = head >= 0.163f && head <= 0.21f;   // 1/6 ~ 1/5
                float score = Math.abs(head - 1f / 5.5f) + (zone ? 0f : 0.5f);
                if (score < bestScore) {
                    step = candStep; max = candMax; segs = n;
                    bestScore = score;
                }
            }

            // 网格横线 + 左侧金额刻度
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(getContext(), 0.8f));
            paint.setColor(gridColor);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            textPaint.setTextSize(Ui.dp(getContext(), 9));
            for (int i = 0; i <= segs; i++) {
                float y = padT + chartH * i / segs;
                canvas.drawLine(padL, y, w - padR, y, paint);
                textPaint.setColor(labelColor);
                canvas.drawText(fmtTick(step * (segs - i)), padL - Ui.dp(getContext(), 5),
                        y + Ui.dp(getContext(), 3), textPaint);
            }

            // Catmull-Rom 样条转三次贝塞尔：真正的平滑曲线，
            // 每个数据点的切线由相邻点决定，曲线过点且处处光滑
            Path path = new Path();
            float stepX = values.length > 1 ? chartW / (values.length - 1) : chartW;
            xs = new float[values.length];
            ys = new float[values.length];
            for (int i = 0; i < values.length; i++) {
                xs[i] = padL + stepX * i;
                float v = Math.max(0, values[i]);   // 负值钳到 0
                ys[i] = padT + chartH * (1 - v / max);
            }
            path.moveTo(xs[0], ys[0]);
            for (int i = 0; i < values.length - 1; i++) {
                float x0 = i == 0 ? xs[0] : xs[i - 1];
                float y0 = i == 0 ? ys[0] : ys[i - 1];
                float x1 = xs[i],     y1 = ys[i];
                float x2 = xs[i + 1], y2 = ys[i + 1];
                float x3 = i + 2 < values.length ? xs[i + 2] : xs[i + 1];
                float y3 = i + 2 < values.length ? ys[i + 2] : ys[i + 1];
                // 切线向量 / 6 = Catmull-Rom 张力 0.5 的贝塞尔控制点
                float c1x = x1 + (x2 - x0) / 6f;
                float c1y = y1 + (y2 - y0) / 6f;
                float c2x = x2 - (x3 - x1) / 6f;
                float c2y = y2 - (y3 - y1) / 6f;
                // 控制点纵向钳在绘图区内，防止样条过冲冲出基线/上边界
                c1y = clamp(c1y, padT, padT + chartH);
                c2y = clamp(c2y, padT, padT + chartH);
                path.cubicTo(c1x, c1y, c2x, c2y, x2, y2);
            }

            // 对比参照线：横向虚线，画在曲线下层，右上角带说明文字
            if (refValue > 0) {
                float refY = padT + chartH * (1 - refValue / max);
                paint.setColor(refPaint.getColor());
                paint.setPathEffect(refPaint.getPathEffect());
                canvas.drawLine(padL, refY, w - padR, refY, paint);
                paint.setPathEffect(null);
                if (refLabel != null) {
                    canvas.drawText(refLabel, w - padR, refY - Ui.dp(getContext(), 4),
                            refTextPaint);
                }
            }

            paint.setColor(lineColor);
            paint.setStrokeWidth(Ui.dp(getContext(), 3f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(path, paint);

            // 选中点：竖向指引线
            if (touchedIndex >= 0 && touchedIndex < xs.length) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dp(getContext(), 1f));
                paint.setColor(0x332E7CF6);
                canvas.drawLine(xs[touchedIndex], padT, xs[touchedIndex], padT + chartH, paint);
            }

            // 数据点
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < values.length; i++) {
                boolean sel = i == touchedIndex;
                paint.setColor(lineColor);
                canvas.drawCircle(xs[i], ys[i], Ui.dp(getContext(), sel ? 5f : 2.5f), paint);
                if (sel) {   // 选中点挖白心，更醒目
                    paint.setColor(0xFFFFFFFF);
                    canvas.drawCircle(xs[i], ys[i], Ui.dp(getContext(), 2.2f), paint);
                }
            }

            // X 轴标签（按 labelStep 间隔显示，避免拥挤）
            textPaint.setColor(labelColor);
            textPaint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < values.length; i += labelStep) {
                if (labels != null && i < labels.length) {
                    canvas.drawText(labels[i], xs[i], h - Ui.dp(getContext(), 6), textPaint);
                }
            }

            // 选中气泡：该点金额
            if (touchedIndex >= 0 && touchedIndex < values.length) {
                String tip = (tips != null && touchedIndex < tips.length && tips[touchedIndex] != null)
                        ? tips[touchedIndex] : fmtYuan(values[touchedIndex]) + " 元";
                drawBubble(canvas, tip, xs[touchedIndex], ys[touchedIndex], padT);
            }
        }

        private void drawBubble(Canvas canvas, String text, float px, float py, float padT) {
            float padH = Ui.dp(getContext(), 8);
            float bw = bubbleTextPaint.measureText(text) + padH * 2;
            float bh = Ui.dp(getContext(), 22);
            // 默认画在点上方；贴顶则翻到下方
            float by = py - bh - Ui.dp(getContext(), 8);
            if (by < padT - Ui.dp(getContext(), 4)) by = py + Ui.dp(getContext(), 8);
            float bx = px - bw / 2;
            // 左右不出界
            float left = Ui.dp(getContext(), 2);
            float right = getWidth() - Ui.dp(getContext(), 2);
            if (bx < left) bx = left;
            if (bx + bw > right) bx = right - bw;

            RectF r = new RectF(bx, by, bx + bw, by + bh);
            canvas.drawRoundRect(r, Ui.dp(getContext(), 6), Ui.dp(getContext(), 6), bubblePaint);
            Paint.FontMetrics fm = bubbleTextPaint.getFontMetrics();
            float ty = by + bh / 2 - (fm.ascent + fm.descent) / 2;
            canvas.drawText(text, bx + bw / 2, ty, bubbleTextPaint);
        }

        private static float clamp(float v, float lo, float hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }

        /**
         * 把任意正值向上取到 1 / 1.5 / 2 / 2.5 / 3 / 4 / 5 / 6 / 8 / 10 × 10^n
         * 的「整刻度」，纵轴刻度线落在人眼好读的数值上。
         * 比旧阶梯（1/2/2.5/5）多了 1.5/3/4/6/8 五档：
         * 阶梯越密，顶部留白越能贴住 1/5~1/6 的目标（跳档从最高 2 倍压到 1.6 倍）。
         */
        private static float niceStep(float raw) {
            if (raw <= 0) return 1;
            double exp = Math.floor(Math.log10(raw));
            double base = Math.pow(10, exp);
            float f = (float) (raw / base);
            float m;
            if (f <= 1) m = 1;
            else if (f <= 1.5f) m = 1.5f;
            else if (f <= 2) m = 2;
            else if (f <= 2.5f) m = 2.5f;
            else if (f <= 3) m = 3;
            else if (f <= 4) m = 4;
            else if (f <= 5) m = 5;
            else if (f <= 6) m = 6;
            else if (f <= 8) m = 8;
            else m = 10;
            return (float) (m * base);
        }

        /** 纵轴刻度文字：大数压成「1.2万」，小数去尾零，控制在 5 字符内 */
        private static String fmtTick(float v) {
            if (v <= 0) return "0";
            if (v >= 10000f) {
                float wv = v / 10000f;
                if (Math.abs(wv - Math.round(wv)) < 0.05f) {
                    return Math.round(wv) + "万";
                }
                return String.format(Locale.CHINA, "%.1f", wv) + "万";
            }
            if (Math.abs(v - Math.round(v)) < 0.005f) {
                return String.valueOf(Math.round(v));
            }
            return String.format(Locale.CHINA, "%.1f", v);
        }

        private static String fmtYuan(float v) {
            if (Math.abs(v - Math.round(v)) < 0.005f) {
                return String.format(Locale.CHINA, "%d", Math.round(v));
            }
            return String.format(Locale.CHINA, "%.2f", v);
        }
    }
}
