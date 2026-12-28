package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

/** One startup check. Identical version labels exist on distinct server and combined artifacts. */
public final class VitrinePack {
    private VitrinePack() {}
    record Pin(String version, String sha256) {}
    static final Map<String,Pin> PINS = Map.of(
            "bigbangdungeon", new Pin("1.7.5", "083e31d4e3edff5f1e897db548108a11e860ca4fb161c6341f9dc526d6989148"),
            "bigbangessentials", new Pin("1.0.2.6+build.1690", "ef0d43a6b878c406cc63eee5eb7dae166587202a323994b3ce9d6038fcf37736"),
            "bigbanggyms", new Pin("0.5.7", "0f753e3e587969e92559221e233985d314a240999a2fd92a58c68ec3a0700978"),
            "bigbangfishing", new Pin("0.3.6", "d0ab60ec4713c59edb8c847ddd33c36dbab2775a9de10a659ae81f3932344f67"),
            "bigbangleaderboards", new Pin("0.2.0", "f783631dc38b142c205ea8958241da0184cbae5808d1d1f1fd9fb9d5948371a7"),
            "easyvip", new Pin("1.6.2", "f63743169ff8c2c4c7d52e0c77f24a4e9ade895b0447f252d434ab60a0c83a4f"),
            "bigbangsafari", new Pin("0.1.4", "9236b74d9b0cea3eaf03975906f79ea2accbe787d6695a39183be4a08af87e6e"),
            "bigminecraftaddons", new Pin("0.8.22+porto.galeria.votes.7.avisos.1", "3a0e4b7c7104dcd5d3283728f44a2511092a14eabb7cca648c02f3854eb5af67"));

    private static final Pin CROWN = new Pin("0.5.8", "f79f326858a4f20e017478fd8bd01e4d5f42823603c809aefffb877f5fb92df0");

    static Pin pin(String id, Map<String,String> mods) {
        if ("bigbanggyms".equals(id) && CROWN.version().equals(mods.get(id))) return CROWN;
        return PINS.get(id);
    }

    static boolean requested(Map<String,String> mods) {
        return pin("bigbanggyms", mods).version().equals(mods.get("bigbanggyms"))
                || PINS.get("bigbangessentials").version().equals(mods.get("bigbangessentials"))
                || PINS.get("bigminecraftaddons").version().equals(mods.get("bigminecraftaddons"));
    }

    static void verify(Map<String,String> mods, Function<String,List<Path>> origins)
            throws IOException, NoSuchAlgorithmException {
        var drift = FieldPack.difference(mods, true);
        if (!drift.isEmpty()) throw new IOException("Unexpected Vitrine inventory " + drift);
        for (var entry : PINS.entrySet()) {
            var paths = origins.apply(entry.getKey());
            if (paths.size() != 1 || !Files.isRegularFile(paths.getFirst()))
                throw new IOException("Unknown mod origin " + entry.getKey());
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(paths.getFirst()), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(pin(entry.getKey(), mods).sha256()))
                throw new IOException("Artifact mismatch " + entry.getKey());
        }
    }

    public static Function<String,String> checkedVersions() {
        var loader = FabricLoader.getInstance();
        Function<String,String> version = id -> loader.getModContainer(id)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
        try {
            var mods = new TreeMap<String,String>();
            for (var mod : loader.getAllMods()) {
                var meta = mod.getMetadata();
                if (!meta.getId().equals("bigbangskills")) mods.put(meta.getId(), meta.getVersion().getFriendlyString());
            }
            if ("0.1.0-hml.26-porto-menu.3".equals(version.apply("bigbangskills"))
                    || Objects.toString(version.apply("bigbangskills"), "").startsWith("0.1.0-hml.26-retro.") || requested(mods)) {
                verify(mods, id -> loader.getModContainer(id).orElseThrow().getOrigin().getPaths());
            }
            return version;
        } catch (Exception | LinkageError failure) {
            // ClassicGate.start resets any previous access and catches the failure before opening gameplay.
            return id -> { throw new IllegalStateException("Unverified Vitrine pack", failure); };
        }
    }
}
