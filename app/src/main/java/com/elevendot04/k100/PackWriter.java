package com.elevendot04.k100;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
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
        final int plate;
        public Icon(String component, byte[] png, int plate) { this.component = component; this.png = png; this.plate = plate; }
    }

    /** A colour for one mode: either a literal ARGB value or a reference to a system colour. */
    public static final class Paint {
        final boolean reference;
        final int value;
        public Paint(boolean reference, int value) { this.reference = reference; this.value = value; }
    }

    public static void write(File out, List<Icon> icons, int version, List<byte[]> shapes,
            Paint bgLight, Paint bgDark, Paint fgLight, Paint fgDark) throws IOException {
        ApkModule apk = new ApkModule();
        TableBlock table = new TableBlock();
        PackageBlock pkg = table.newPackage(0x7f, PACKAGE);
        // some launchers only read the compiled res/xml copies, so write those beside the asset
        ResXmlDocument compiled = new ResXmlDocument();
        ResXmlElement compiledRoot = compiled.newElement("resources");
        ResXmlDocument drawables = new ResXmlDocument();
        ResXmlElement drawableRoot = drawables.newElement("resources");
        int firstIcon = 0;
        // Android picks the light or night value itself, so the pack follows the system without K100 running
        int background = colour(pkg, "k_bg", bgLight, bgDark);
        int foreground = colour(pkg, "k_fg", fgLight, fgDark);
        int[] plates = new int[shapes.size()];
        for (int i = 0; i < plates.length; i++) plates[i] = png(apk, pkg, "shape_" + i, shapes.get(i));
        StringBuilder filter = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n");
        for (int i = 0; i < icons.size(); i++) {
            String name = "icon_" + i;
            int glyph = png(apk, pkg, "glyph_" + i, icons.get(i).png);
            ResXmlDocument layers = new ResXmlDocument();
            ResXmlElement list = layers.newElement("layer-list");
            list.getOrCreateNamespace("http://schemas.android.com/apk/res/android", "android");
            tinted(list, plates[icons.get(i).plate], background);
            tinted(list, glyph, foreground);
            layers.refreshFull();
            String path = "res/drawable/" + name + ".xml";
            com.reandroid.arsc.value.Entry entry = pkg.getOrCreate("", "drawable", name);
            entry.setValueAsString(path);
            apk.add(new ByteInputSource(layers.getBytes(), path));
            if (i == 0) firstIcon = entry.getResourceId();
            ResXmlElement item = compiledRoot.newElement("item");
            attribute(item, "component", "ComponentInfo{" + icons.get(i).component + "}");
            attribute(item, "drawable", name);
            attribute(drawableRoot.newElement("item"), "drawable", name);
            filter.append("<item component=\"ComponentInfo{").append(icons.get(i).component)
                  .append("}\" drawable=\"").append(name).append("\"/>\n");
        }
        filter.append("</resources>\n");
        apk.add(new ByteInputSource(filter.toString().getBytes(StandardCharsets.UTF_8), "assets/appfilter.xml"));

        xml(apk, pkg, "appfilter", compiled);
        xml(apk, pkg, "drawable", drawables);
        goTheme(apk, pkg);

        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName(PACKAGE);
        manifest.setVersionCode(version);
        manifest.setVersionName(String.valueOf(version));
        manifest.setMinSdkVersion(33);
        manifest.setTargetSdkVersion(35);
        ResXmlElement application = manifest.getOrCreateApplicationElement();
        application.getOrCreateAndroidAttribute("label", 0x01010001).setValueAsString("K100 Pack");
        application.getOrCreateAndroidAttribute("hasCode", 0x0101000c).setValueAsBoolean(false);
        if (firstIcon != 0) application.getOrCreateAndroidAttribute("icon", 0x01010002)
                .setTypeAndData(com.reandroid.arsc.value.ValueType.REFERENCE, firstIcon);
        ResXmlElement activity = application.newElement("activity");
        named(activity, "android.app.Activity");
        activity.getOrCreateAndroidAttribute("exported", 0x01010010).setValueAsBoolean(true);
        ResXmlElement main = activity.newElement("intent-filter");
        named(main.newElement("action"), "android.intent.action.MAIN");
        named(main.newElement("category"), "android.intent.category.LAUNCHER");
        // Mirrors the filters of a pack that realme does list. "actions | categories", D = DEFAULT.
        String[] filters = {
            "org.adw.launcher.THEMES|D org.icontheme.CHANGES_WITH_MATERIAL_YOU_COLORS org.icontheme.FALLBACK_TO_THEMED_ICON",
            "android.intent.action.MAIN com.gau.go.launcherex.theme|D",
            "com.gau.go.launcherex.theme com.zeroteam.zerolauncher.theme android.intent.action.MAIN|",
            "com.gridappsinc.launcher.theme.apk_action|D",
            "com.motorola.launcher.ACTION_ICON_PACK com.motorola.launcher3.ICON_PACK_CHANGED|D",
            "android.intent.action.MAIN home.solo.launcher.free.THEMES home.solo.launcher.free.ACTION_ICON|",
            "com.tsf.shell.themes|D",
            "ginlemon.smartlauncher.THEMES|D",
            "com.sonymobile.home.ICON_PACK|D",
            "android.intent.action.MAIN com.vivid.launcher.theme|D",
            "one.zagura.IonLauncher.ICON_PACK|D",
            "app.mlauncher.APPLY_ICONS app.mlauncher.THEME|D",
            "org.adw.launcher.icons.ACTION_PICK_ICON|D",
            "com.phonemetra.turbo.launcher.icons.ACTION_PICK_ICON|D",
            "ch.deletescape.lawnchair.ICONPACK ch.deletescape.lawnchair.PICK_ICON|",
            "com.novalauncher.THEME|com.novalauncher.category.CUSTOM_ICON_PICKER",
            "com.novalauncher.THEME|D",
            "net.oneplus.launcher.icons.ACTION_PICK_ICON|D",
            "com.teslacoilsw.launcher.THEME|D",
            "com.anddoes.launcher.THEME|D",
            "com.fede.launcher.THEME_ICONPACK|D",
        };
        for (String spec : filters) {
            String[] parts = spec.split("\\|", -1);
            ResXmlElement filterElement = activity.newElement("intent-filter");
            for (String action : parts[0].split(" ")) named(filterElement.newElement("action"), action);
            for (String category : parts[1].split(" ")) {
                if (category.isEmpty()) continue;
                named(filterElement.newElement("category"), category.equals("D") ? "android.intent.category.DEFAULT" : category);
            }
        }
        table.refreshFull();
        manifest.refreshFull();
        apk.setTableBlock(table);
        apk.setManifest(manifest);
        apk.writeApk(out);
        apk.close();
    }

    private static void attribute(ResXmlElement element, String name, String value) {
        element.getOrCreateAttribute(name, 0).setValueAsString(value);
    }

    private static void xml(ApkModule apk, PackageBlock pkg, String name, ResXmlDocument document) {
        String path = "res/xml/" + name + ".xml";
        pkg.getOrCreate("", "xml", name).setValueAsString(path);
        document.refreshFull();
        apk.add(new ByteInputSource(document.getBytes(), path));
    }

    /** GO-launcher style theme description, which the working pack also ships. */
    private static void goTheme(ApkModule apk, PackageBlock pkg) {
        String head = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n";
        String theme = head + "<theme><version>1</version><pkgName>" + PACKAGE
                + "</pkgName><themeName>K100 Pack</themeName><themeInfo>Monochrome icons</themeInfo></theme>";
        asset(apk, "themecfg", theme);
        asset(apk, "desk", head + "<Desk Version=\"1.0\" VersionCode=\"1\" Wallpaper=\"\" ScollWallpaper=\"false\" WallpaperFill=\"0\" />");
        asset(apk, "app_func_theme", head + "<Theme version=\"1\"><AppSetting grid_format=\"1\" /></Theme>");
        ResXmlDocument compiled = new ResXmlDocument();
        ResXmlElement root = compiled.newElement("theme");
        String[][] fields = {{"version", "1"}, {"pkgName", PACKAGE}, {"themeName", "K100 Pack"}, {"themeInfo", "Monochrome icons"}};
        for (String[] field : fields) root.newElement(field[0]).newText().setText(field[1]);
        xml(apk, pkg, "themecfg", compiled);
    }

    private static void asset(ApkModule apk, String name, String text) {
        apk.add(new ByteInputSource(text.getBytes(StandardCharsets.UTF_8), "assets/" + name + ".xml"));
    }

    private static int colour(PackageBlock pkg, String name, Paint light, Paint dark) {
        com.reandroid.arsc.value.Entry entry = null;
        for (String mode : new String[] {"", "-night"}) {
            Paint paint = mode.isEmpty() ? light : dark;
            entry = pkg.getOrCreate(mode, "color", name);
            if (paint.reference) entry.setValueAsReference(paint.value);
            else entry.setValueAsRaw(com.reandroid.arsc.value.ValueType.COLOR_ARGB8, paint.value);
        }
        return entry.getResourceId();
    }

    private static int png(ApkModule apk, PackageBlock pkg, String name, byte[] data) {
        String path = "res/drawable-nodpi/" + name + ".png";
        com.reandroid.arsc.value.Entry entry = pkg.getOrCreate("-nodpi", "drawable", name);
        entry.setValueAsString(path);
        apk.add(new ByteInputSource(data, path));
        return entry.getResourceId();
    }

    private static void tinted(ResXmlElement list, int drawable, int colour) {
        ResXmlElement bitmap = list.newElement("item").newElement("bitmap");
        bitmap.getOrCreateAndroidAttribute("src", 0x01010119)
                .setTypeAndData(com.reandroid.arsc.value.ValueType.REFERENCE, drawable);
        bitmap.getOrCreateAndroidAttribute("tint", 0x01010121)
                .setTypeAndData(com.reandroid.arsc.value.ValueType.REFERENCE, colour);
    }

    private static void named(ResXmlElement element, String value) {
        element.getOrCreateAndroidAttribute("name", 0x01010003).setValueAsString(value);
    }
}
