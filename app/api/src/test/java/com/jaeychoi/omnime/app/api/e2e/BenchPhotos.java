package com.jaeychoi.omnime.app.api.e2e;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.ImageIO;

/**
 * 실측의 사진 — 문항이 돌 때 글 몇 줄을 그려 만든다. 날짜가 실측하는 날을 따라가야 해서 파일로 두지 않고, 실제 사람의 사진도 쓰지 않는다.
 *
 * <p>그린 사진은 객체 키로 들고 있다가 {@link AgentBenchConfig}의 사진 주소 대역이 {@code data:} 주소로 모델에 건넨다 — 저장소 주소를 만들
 * 버킷이 시험에는 없다.
 */
final class BenchPhotos {
    private static final Map<String, byte[]> DRAWN = new ConcurrentHashMap<>();
    private static final int WIDTH = 720;
    private static final int LINE = 56;

    private BenchPhotos() {}

    /** 첫 줄은 크게, 나머지는 보통 크기로 그린다. 그린 사진의 객체 키를 돌려준다. */
    static String draw(String name, List<String> lines) {
        BufferedImage image = new BufferedImage(WIDTH, 120 + LINE * lines.size(), BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        pen.setColor(new Color(0xFAF7F0));
        pen.fillRect(0, 0, image.getWidth(), image.getHeight());
        pen.setColor(new Color(0x222222));
        int y = 80;
        for (int index = 0; index < lines.size(); index++) {
            pen.setFont(new Font("Apple SD Gothic Neo", index == 0 ? Font.BOLD : Font.PLAIN, index == 0 ? 40 : 30));
            pen.drawString(lines.get(index), 48, y);
            y += LINE;
        }
        pen.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException broke) {
            throw new UncheckedIOException(broke);
        }
        String objectKey = "bench/photos/" + name + "-" + System.nanoTime() + ".png";
        DRAWN.put(objectKey, png.toByteArray());
        return objectKey;
    }

    /**
     * 실제 가정통신문처럼 빽빽한 한 쪽 — 앱이 올리는 크기(긴 변 1024px)의 724×1024에 14px 글씨, 줄 간격 19px. 넘치는 줄은 잘린다(그리는
     * 쪽이 줄 수를 맞춘다).
     */
    static String drawPage(String name, List<String> lines) {
        BufferedImage image = new BufferedImage(724, 1024, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        pen.setColor(Color.WHITE);
        pen.fillRect(0, 0, image.getWidth(), image.getHeight());
        pen.setColor(new Color(0x111111));
        int y = 36;
        for (int index = 0; index < lines.size(); index++) {
            pen.setFont(new Font("Apple SD Gothic Neo", index == 0 ? Font.BOLD : Font.PLAIN, index == 0 ? 18 : 14));
            pen.drawString(lines.get(index), 24, y);
            y += index == 0 ? 28 : 19;
        }
        pen.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException broke) {
            throw new UncheckedIOException(broke);
        }
        String objectKey = "bench/photos/" + name + "-" + System.nanoTime() + ".png";
        DRAWN.put(objectKey, png.toByteArray());
        String dump = System.getProperty("omnime.bench.dump-photos", "");
        if (!dump.isBlank()) {
            try {
                java.nio.file.Files.createDirectories(java.nio.file.Path.of(dump));
                java.nio.file.Files.write(java.nio.file.Path.of(dump, name + ".png"), png.toByteArray());
            } catch (IOException broke) {
                throw new UncheckedIOException(broke);
            }
        }
        return objectKey;
    }

    static int size(String objectKey) {
        return DRAWN.get(objectKey).length;
    }

    static String dataUrl(String objectKey) {
        byte[] png = DRAWN.get(objectKey);
        if (png == null) {
            throw new IllegalStateException("no bench photo " + objectKey);
        }
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
    }
}
