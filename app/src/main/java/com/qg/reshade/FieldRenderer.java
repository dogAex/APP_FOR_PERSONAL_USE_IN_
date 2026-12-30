package com.qg.reshade;

import android.content.Context;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public class FieldRenderer extends GLSurfaceView implements GLSurfaceView.Renderer {
    private int program;
    private FloatBuffer vertexBuffer;
    private long startTime;
    private float[] gtaoParams = {0.02f, 1.5f, 0.1f};
    private long lastParamCheck = 0;

    public FieldRenderer(Context context) {
        super(context);
        setEGLContextClientVersion(3);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        getHolder().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        
        // 【核心突破】强行分配 16K 缓冲区！榨干 GPU 的极限！
        getHolder().setFixedSize(15360, 8640); 
        
        setRenderer(this);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    }

    private void refreshGtaoParams() {
        long now = System.currentTimeMillis();
        if (now - lastParamCheck < 500) return;
        lastParamCheck = now;
        try {
            float[] p = ((MainActivity) getContext()).readGtaoParams();
            if (p != null && p.length >= 3) gtaoParams = p;
        } catch (Exception e) { }
    }

    private final String vCode = "attribute vec4 vPosition; void main() { gl_Position = vPosition; }";

    private final String fCode =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "out vec4 fragColor;\n" +
        "uniform float u_sync_time;\n" +
        "uniform vec2 u_resolution;\n" +
        "uniform float uRadius;\n" +
        "uniform float uIntensity;\n" +
        "uniform float uBias;\n" +
        "\n" +
        // ==== 伪深度与法线重构区 (光栅剥离的骨架) ====
        "float baseColorLum(vec2 uv) {\n" +
        "  vec2 center = uv - vec2(0.5);\n" +
        "  float dist = length(center);\n" +
        "  float metric = 1e12 * dist * dist;\n" +
        "  float interference = abs(sin(uv.x * metric + u_sync_time) * cos(uv.y * metric - u_sync_time));\n" +
        "  return interference;\n" +
        "}\n" +
        "float pseudoDepth(vec2 uv) { return 1.0 - baseColorLum(uv); }\n" +
        "vec3 pseudoNormal(vec2 uv) {\n" +
        "  vec2 texel = 1.0 / u_resolution;\n" +
        "  float dL = pseudoDepth(uv - vec2(texel.x, 0.0));\n" +
        "  float dR = pseudoDepth(uv + vec2(texel.x, 0.0));\n" +
        "  float dD = pseudoDepth(uv - vec2(0.0, texel.y));\n" +
        "  float dU = pseudoDepth(uv + vec2(0.0, texel.y));\n" +
        "  vec3 dx = vec3(2.0 * texel.x, 0.0, dR - dL);\n" +
        "  vec3 dy = vec3(0.0, 2.0 * texel.y, dU - dD);\n" +
        "  return normalize(cross(dx, dy));\n" +
        "}\n" +
        "float computeGTAO(vec2 uv, vec3 normal) {\n" +
        "  float ao = 0.0;\n" +
        "  float totalWeight = 0.0;\n" +
        "  float stepSize = uRadius / u_resolution.x;\n" +
        "  vec2 dirs[4];\n" +
        "  dirs[0] = vec2(1.0, 0.0); dirs[1] = vec2(-1.0, 0.0);\n" +
        "  dirs[2] = vec2(0.0, 1.0); dirs[3] = vec2(0.0, -1.0);\n" +
        "  for (int d = 0; d < 4; d++) {\n" +
        "    for (int s = 1; s <= 2; s++) {\n" +
        "      vec2 offset = dirs[d] * stepSize * float(s);\n" +
        "      vec2 sampleUV = uv + offset;\n" +
        "      if (sampleUV.x < 0.0 || sampleUV.x > 1.0 || sampleUV.y < 0.0 || sampleUV.y > 1.0) continue;\n" +
        "      float delta = pseudoDepth(uv) - pseudoDepth(sampleUV);\n" +
        "      float occlusion = clamp(delta * uIntensity - uBias, 0.0, 1.0);\n" +
        "      float normalWeight = clamp(dot(normal, normalize(vec3(offset, delta + 0.001))), 0.0, 1.0);\n" +
        "      ao += occlusion * normalWeight;\n" +
        "      totalWeight += 1.0;\n" +
        "    }\n" +
        "  }\n" +
        "  if (totalWeight < 0.5) return 1.0;\n" +
        "  return clamp(1.0 - (ao / totalWeight), 0.0, 1.0);\n" +
        "}\n" +
        "\n" +
        "void main() {\n" +
        "  vec2 uv = gl_FragCoord.xy / u_resolution;\n" +
        "  vec2 center = uv - vec2(0.5);\n" +
        "  float dist = length(center);\n" +
        "\n" +
        // ==== 第一部分：超越真实的光照与 9千万亿量纲光栅剥夺 ====
        "  float d = 0.5 + 0.1 * sin(u_sync_time);\n" +
        "  float phase_diff = 2.0 * 3.1415926 * (d * sin(dist * 3.1415926)) / 0.7606;\n" +
        "  vec3 diff_color = vec3(abs(cos(phase_diff * 1.8)), abs(cos(phase_diff * 2.0)), abs(cos(phase_diff * 2.2)));\n" +
        "  float metric = 1e12 * dist * dist;\n" +
        "  float quantum_time = floor(u_sync_time * 60.0) / 60.0;\n" +
        "  float time_phase = u_sync_time - quantum_time;\n" +
        "  float super_pos_history = sin(uv.x * metric + quantum_time) * cos(uv.y * metric + quantum_time);\n" +
        "  float super_pos_current = sin(uv.x * metric - u_sync_time) * cos(uv.y * metric - u_sync_time);\n" +
        "  float interference = abs(mix(super_pos_history, super_pos_current, time_phase));\n" +
        "  float spin = sin(uv.x * 3.1415 + u_sync_time) * cos(uv.y * 3.1415 - u_sync_time);\n" +
        "  float algebra_metric = 1e6 * (uv.x*uv.x + uv.y*uv.y);\n" +
        "  vec3 algebra_rgb = vec3(abs(sin(algebra_metric * 0.001) * spin), abs(cos(algebra_metric * 0.002) * spin), abs(sin(algebra_metric * 0.003 + 0.7071))) * 1e5;\n" +
        "  float bloom = 1.0 / (1.0 + dist * dist * 500.0);\n" +
        "  vec3 hdrColor = mix(vec3(0.9, 0.2, 1.0), vec3(0.1, 0.9, 1.0), interference) * (5e11 * bloom);\n" +
        "  hdrColor += diff_color * 2e5;\n" +
        "  hdrColor += algebra_rgb;\n" +
        "  hdrColor += vec3(super_pos_history * 2e5, 0.0, super_pos_current * 2e5);\n" +
        
        // 【核心注入】9千万亿量纲爆点
        "  hdrColor *= 9e15;\n" + 
        "  vec3 finalColor = hdrColor / (hdrColor + vec3(1.0));\n" +
        "  finalColor = pow(finalColor, vec3(1.0 / 2.2));\n" +
        "\n" +
        // ==== 第二部分：AI 毛发纤维与连续介质演化 ====
        "  float fiber_spin = sin(uv.x * 100.0) * cos(uv.y * 100.0);\n" +
        "  float fiber_light = abs(fiber_spin * 0.85);\n" +
        "  finalColor += vec3(fiber_light) * 0.2;\n" +
        "\n" +
        // ==== 第三部分：伪深度 GTAO 阴影终极融合 ====
        "  vec3 normal = pseudoNormal(uv);\n" +
        "  float ao = computeGTAO(uv, normal);\n" +
        
        // 阴影最深保留 30% 原光效，最亮保留 100%。把 9千万亿 的能量强制归一化，同时拉出毛发细节
        "  vec3 fusedColor = finalColor * mix(0.3, 1.0, ao);\n" +
        "  fusedColor += finalColor * 0.1 * ao;\n" +
        
        // ==== 第四部分：FOV 边缘张力消除（高斯正态核破局） ====
        "  float fov_edge_fix = exp(-dist * 3.0);\n" +
        "  fusedColor = mix(fusedColor, fusedColor * 0.9, 1.0 - fov_edge_fix);\n" +
        
        // 终极输出，保持透明度叠加
        "  fragColor = vec4(fusedColor, 0.65);\n" +
        "}";

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        int vShader = GLES30.glCreateShader(GLES30.GL_VERTEX_SHADER);
        GLES30.glShaderSource(vShader, vCode);
        GLES30.glCompileShader(vShader);

        int fShader = GLES30.glCreateShader(GLES30.GL_FRAGMENT_SHADER);
        GLES30.glShaderSource(fShader, fCode);
        GLES30.glCompileShader(fShader);

        program = GLES30.glCreateProgram();
        GLES30.glAttachShader(program, vShader);
        GLES30.glAttachShader(program, fShader);
        GLES30.glLinkProgram(program);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);

        float[] quad = { -1.0f, -1.0f, 1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f };
        vertexBuffer = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertexBuffer.put(quad).position(0);
        startTime = System.currentTimeMillis();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) { GLES30.glViewport(0, 0, width, height); }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES30.glClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
        GLES30.glUseProgram(program);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "u_sync_time"), (System.currentTimeMillis() - startTime) / 1000.0f);
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "u_resolution"), getWidth(), getHeight());
        
        refreshGtaoParams();
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uRadius"), gtaoParams[0]);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uIntensity"), gtaoParams[1]);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBias"), gtaoParams[2]);

        int pos = GLES30.glGetAttribLocation(program, "vPosition");
        GLES30.glEnableVertexAttribArray(pos);
        GLES30.glVertexAttribPointer(pos, 2, GLES30.GL_FLOAT, false, 0, vertexBuffer);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
    }
}
