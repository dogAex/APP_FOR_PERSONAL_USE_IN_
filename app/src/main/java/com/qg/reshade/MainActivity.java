package com.qg.reshade;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.TextView;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    static { 
        try { System.loadLibrary("qgreshade"); } catch (Exception e) {}
    }
    private native String probeKernel();
    private native float[] getGtaoParams();
    
    private static final int SHIZUKU_REQUEST_CODE = 1003;

    public float[] readGtaoParams() { 
        return getGtaoParams(); 
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // 显示底层探针状态，同时保留渲染器
        TextView tv = new TextView(this);
        tv.setTextSize(16);
        tv.setPadding(40, 40, 40, 40);
        setContentView(tv);
        
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    String res = probeKernel();
                    tv.setText("=== QG ReShade 内核演化 ===\n\n" + res + "\n\n(已挂载超弦算子，正在初始化场论渲染...)");
                } else {
                    tv.setText("⚠️ 需要 Shizuku 授权...");
                    Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
                }
            } else {
                tv.setText("❌ Shizuku 服务未启动！\n请先去后台打开 Shizuku App 启动服务。");
            }
        } catch (Throwable t) {
            tv.setText("⚠️ Shizuku 接口异常: " + t.toString());
        }

        // 挂载全屏渲染器（实际画面由 FieldRenderer 接管）
        // 为了不遮挡文字，可以在需要时切换；这里先加载渲染器
        new android.os.Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                setContentView(new FieldRenderer(MainActivity.this));
            }
        }, 2000); // 2秒后切到渲染画面
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == SHIZUKU_REQUEST_CODE) recreate();
    }
}
