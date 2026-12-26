import com.bigbangcraft.bigbangskills.common.config.PilotAccess;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public class PilotAccessProbe {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Path file = dir.resolve("pilot-players.txt");
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var unrestricted = PilotAccess.load(file, false);
        if (unrestricted.restricted() || !unrestricted.admits(a) || !unrestricted.admits(b)) throw new AssertionError("public");
        try { PilotAccess.load(file, true); throw new AssertionError("missing pilot roster accepted"); }
        catch (java.io.IOException expected) { }
        Files.writeString(file, a + "\n");
        var restricted = PilotAccess.load(file, false);
        if (!restricted.restricted() || !restricted.admits(a) || restricted.admits(b)) throw new AssertionError("roster");
        Files.writeString(file, a + "\n" + b + "\n00000000-0000-0000-0000-000000000003\n00000000-0000-0000-0000-000000000004\n00000000-0000-0000-0000-000000000005\n");
        try { PilotAccess.load(file, false); throw new AssertionError("cap bypassed"); }
        catch (IllegalArgumentException expected) { }
        System.out.println("PASS public explicit non-pilot, pilot missing closed, roster and 4-player cap");
    }
}
