package ru.mylessons.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Живой предпросмотр виджета внутри окна настроек вида. */
public class PreviewView extends View {
    private Store.Look look;
    private int cat = 2;
    private final android.graphics.Paint checker = new android.graphics.Paint();

    public PreviewView(Context c, AttributeSet a) {
        super(c, a);
        checker.setColor(0xFF2C2C2E);
    }

    public void setLook(Store.Look l, int cat) {
        this.look = l;
        this.cat = cat;
        requestLayout();
        invalidate();
    }

    public void refresh() {
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int[] m = Store.getMeasured(getContext(), cat);
        int h = Math.round(w * m[1] / (float) Math.max(1, m[0]));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (look == null) return;
        int[] m = Store.getMeasured(getContext(), cat);
        RectF a = new RectF(0, 0, getWidth(), getHeight());
        c.drawRect(a, checker);
        float u = getWidth() / (float) m[0];
        WidgetRenderer.drawBackground(getContext(), c, a, look.radius * u, look, cat);
        WidgetRenderer.drawContent(getContext(), c, a, u, WidgetRenderer.sample(getContext(), look), look, cat != 0);
    }
}
