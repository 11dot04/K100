package com.elevendot04.k100;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Writes an unsigned icon pack APK: one PNG per app, listed in assets/appfilter.xml. */
public final class PackWriter {
    public static final String PACKAGE = "com.elevendot04.k100.pack";

    public static final class Icon {
        final String component;
        final byte[] png;
        public Icon(String component, byte[] png) { this.component = component; this.png = png; }
    }

    public static void write(File out, List<Icon> icons, int version) throws IOException {
        ApkModule apk = new ApkModule();
        TableBlock table = new TableBlock();
        PackageBlock pkg = table.newPackage(0x7f, PACKAGE);
        StringBuilder filter = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n");
        for (int i = 0; i < icons.size(); i++) {
            String name = "icon_" + i;
            String path = "res/drawable-nodpi/" + name + ".png";
            pkg.getOrCreate("-nodpi", "drawable", name).setValueAsString(path);
            apk.add(new ByteInputSource(icons.get(i).png, path));
            filter.append("<item component=\"ComponentInfo{").append(icons.get(i).component)
                  .append("}\" drawable=\"").append(name).append("\"/>\n");
        }
        filter.append("</resources>\n");
        apk.add(new ByteInputSource(filter.toString().getBytes(StandardCharsets.UTF_8), "assets/appfilter.xml"));

        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName(PACKAGE);
        manifest.setVersionCode(version);
        manifest.setVersionName(String.valueOf(version));
        manifest.setMinSdkVersion(33);
        manifest.setTargetSdkVersion(35);
        ResXmlElement application = manifest.getOrCreateApplicationElement();
        application.getOrCreateAndroidAttribute("label", 0x01010001).setValueAsString("K100 Pack");
        application.getOrCreateAndroidAttribute("hasCode", 0x0101000c).setValueAsBoolean(false);
        ResXmlElement activity = application.newElement("activity");
        named(activity, "android.app.Activity");
        activity.getOrCreateAndroidAttribute("exported", 0x01010010).setValueAsBoolean(true);
        String[] themes = {"com.novalauncher.THEME", "org.adw.launcher.THEMES", "com.gau.go.launcherex.theme"};
        for (String action : themes) {
            ResXmlElement filterElement = activity.newElement("intent-filter");
            named(filterElement.newElement("action"), action);
            named(filterElement.newElement("category"), "android.intent.category.DEFAULT");
        }
        table.refreshFull();
        manifest.refreshFull();
        apk.setTableBlock(table);
        apk.setManifest(manifest);
        apk.writeApk(out);
        apk.close();
    }

    private static void named(ResXmlElement element, String value) {
        element.getOrCreateAndroidAttribute("name", 0x01010003).setValueAsString(value);
    }
}
