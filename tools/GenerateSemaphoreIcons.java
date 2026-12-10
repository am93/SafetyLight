package org.brlog.safetylight.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

import org.brlog.safetylight.model.Environment;

/**
 * Regenerates the static toolbar icons (all lights off) from {@link BadgeRaster}. Not part of the plug-in. From the
 * project root: {@code javac -d out tools/GenerateSemaphoreIcons.java SafetyLight/src/org/brlog/safetylight/model/*.java
 * SafetyLight/src/org/brlog/safetylight/settings/Contrast.java SafetyLight/src/org/brlog/safetylight/ui/BadgeRaster.java
 * SafetyLight/src/org/brlog/safetylight/ui/EnvironmentPalette.java}, then
 * {@code java -cp out org.brlog.safetylight.ui.GenerateSemaphoreIcons SafetyLight/icons}.
 */
public final class GenerateSemaphoreIcons {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        write(dir, "semaphore.png", 64, 16);
        write(dir, "semaphore@1.5x.png", 96, 24);
        write(dir, "semaphore@2x.png", 128, 32);
    }

    private static void write(File dir, String name, int w, int h) throws Exception {
        int[] argb = BadgeRaster.argb(Environment.UNKNOWN, w, h);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, w, h, argb, 0, w);
        ImageIO.write(img, "png", new File(dir, name));
    }
}
