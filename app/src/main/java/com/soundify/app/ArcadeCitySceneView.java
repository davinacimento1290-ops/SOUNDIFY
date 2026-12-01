package com.soundify.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Native animated city artwork for the Arcade lobby. No WebView or remote assets. */
public final class ArcadeCitySceneView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long started = SystemClock.uptimeMillis();

    public ArcadeCitySceneView(Context context) {
        super(context);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(), h=getHeight();
        if (w<=0 || h<=0) return;
        float t=(SystemClock.uptimeMillis()-started)/1000f;
        p.setShader(new LinearGradient(0,0,w,h,new int[]{0xFF101C3A,0xFF54264F,0xFF111827},null,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p); p.setShader(null);
        // Distant glow and moon.
        p.setColor(0x665AB8E8); c.drawCircle(w*.78f,h*.25f,h*.15f,p);
        p.setColor(0xFFE8E8F4); c.drawCircle(w*.78f,h*.25f,h*.055f,p);
        // Skyline with deterministic building heights and lit windows.
        float base=h*.72f;
        for(int i=0;i<18;i++){
            float bw=w/15f, x=i*w/16f;
            float bh=h*(.18f+((i*37)%11)/35f);
            p.setColor(i%3==0?0xFF10172A:0xFF151B2D);
            c.drawRect(x,base-bh,x+bw,base,p);
            for(int r=0;r<4;r++) for(int col=0;col<2;col++){
                if((i+r+col)%3==0){p.setColor(0xFFFFC86B); c.drawRect(x+bw*(.2f+col*.38f),base-bh+h*(.045f+r*.055f),x+bw*(.29f+col*.38f),base-bh+h*(.075f+r*.055f),p);}
            }
        }
        // Road perspective and lane markings.
        Path road=new Path(); road.moveTo(w*.35f,base); road.lineTo(w*.65f,base); road.lineTo(w*1.12f,h); road.lineTo(-w*.12f,h); road.close();
        p.setColor(0xFF090E19); c.drawPath(road,p);
        p.setColor(0xFF46516A); p.setStrokeWidth(Math.max(1,h*.006f));
        c.drawLine(w*.5f,base,w*.5f,h,p);
        for(int i=0;i<5;i++){float y=base+(h-base)*(i+1)/6f; float half=(y-base)*.25f;
            p.setColor(0xFFB5A9A0); c.drawRoundRect(w*.5f-half,y,w*.5f+half,y+h*.012f,4,4,p);}
        // Passing light trails.
        float phase=(t*.23f)%1f;
        for(int i=0;i<3;i++){
            float x=((phase+i*.34f)%1f)*w;
            p.setColor(i%2==0?0xCC28D9FF:0xCCFF4F91); p.setStrokeWidth(h*.008f);
            c.drawLine(x,h*.84f,x+w*.13f,h*.84f,p);
        }
        // Stylized original sports car moving along the road.
        float carX=w*(.5f+.13f*(float)Math.sin(t*.65f));
        float carY=h*.79f;
        p.setColor(0xFF05070D); c.drawRoundRect(carX-w*.13f,carY,carX+w*.13f,carY+h*.105f,h*.025f,h*.025f,p);
        p.setColor(0xFF1D9BC4);
        Path body=new Path(); body.moveTo(carX-w*.15f,carY+h*.055f); body.lineTo(carX-w*.105f,carY+h*.01f); body.lineTo(carX+w*.085f,carY+h*.01f); body.lineTo(carX+w*.15f,carY+h*.055f); body.close(); c.drawPath(body,p);
        p.setColor(0xFFBCEBFF); c.drawRoundRect(carX-w*.075f,carY+h*.018f,carX+w*.055f,carY+h*.05f,h*.012f,h*.012f,p);
        p.setColor(0xFFFF3D72); c.drawRect(carX-w*.135f,carY+h*.06f,carX-w*.105f,carY+h*.075f,p); c.drawRect(carX+w*.105f,carY+h*.06f,carX+w*.135f,carY+h*.075f,p);
        // Vignette.
        p.setShader(new LinearGradient(0,0,0,h,0x22000000,0xAA050711,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p); p.setShader(null);
        postInvalidateDelayed(33);
    }
}
