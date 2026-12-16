package orbis.launcher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Offline profiles need a one-time Microsoft ownership verification, then persist until removed. */
public final class OfflineAccountsTest {
    private OfflineAccountsTest() { }

    public static void main(String[] args) throws Exception {
        run(args.length == 0 ? Files.createTempDirectory("offline-accounts-") : Path.of(args[0]));
        System.out.println("Verified-owner offline accounts passed");
    }

    static void run(Path root) throws Exception {
        Path home = root.resolve("home"), runner = root.resolve("runner");
        AccountStore store = new AccountStore(home, runner);
        rejected(() -> add(store, "LocalPlayer"), "fresh installation must reject offline creation");
        store.putMicrosoft("0123456789abcdef0123456789abcdef", "Owner", "client", "refresh");
        AccountStore.Account offline = add(store, "LocalPlayer");
        check(offline.kind().equals("offline"), "creates an explicit offline profile");
        check(offline.uuid().equals("c6d762506d42328ebfce7a3312675f70"), "uses Minecraft's standard offline UUID");
        rejected(() -> add(store, "LocalPlayer"), "duplicate offline names are rejected");
        check(!offline.uuid().equals(store.defaultAccount().uuid()), "offline UUID is separate from premium identity");
        rejected(() -> add(store, "bad name"), "offline names must be valid Minecraft names");
        store.selectDefault(offline.id());
        AccountStore reopened = new AccountStore(home, runner);
        check(reopened.resolveAccount("").id().equals(offline.id()), "offline selection survives restart");
        // No Microsoft configuration exists: this must succeed without contacting authentication services.
        AccountStore.Session session = new MicrosoftAuthClient(reopened, home).refresh(offline.id());
        check(session.username().equals("LocalPlayer") && session.uuid().equals(offline.uuid()),
                "offline launch uses its own identity");
        check(session.accessToken().equals("0") && session.userType().equals("legacy")
                && session.xuid().isEmpty() && session.clientId().isEmpty(), "no premium tokens in offline sessions");
        check(LaunchRequest.decode(LaunchRequest.create("instance", offline.id()).encode()).accountId().equals(offline.id()),
                "offline identity survives the restart request");
        reopened.putMicrosoft("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "OtherOwner", "client", "refresh2");
        reopened.remove("0123456789abcdef0123456789abcdef");
        check(new MicrosoftAuthClient(reopened, home).refresh(offline.id()).username().equals("LocalPlayer"),
                "one remaining verified owner keeps offline sessions enabled");
        reopened.clearCredential("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        check(reopened.hasOwnedMinecraft(), "a one-time verified owner keeps offline play and installs after the token is lost");
        check(new MicrosoftAuthClient(reopened, home).refresh(offline.id()).username().equals("LocalPlayer"),
                "offline launch works after the Microsoft credential expires");
        reopened.selectDefault(offline.id());
        check(add(reopened, "Another").username().equals("Another"), "offline accounts can still be added after the token is lost");
        reopened.putMicrosoft("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "OtherOwner", "client", "refresh3");
        reopened.remove("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        check(reopened.hasOwnedMinecraft(), "last premium sign-out keeps the verified-owner marker");
        check(new MicrosoftAuthClient(reopened, home).refresh(offline.id()).username().equals("LocalPlayer"),
                "last premium sign-out does not block offline launch");
        AccountStore afterSignOut = new AccountStore(home, runner);
        check(afterSignOut.list().stream().filter(a -> a.kind().equals("offline")).count() == 2,
                "offline profiles persist across restart after the last sign-out");
        check(afterSignOut.defaultAccount() != null && afterSignOut.defaultAccount().id().equals(offline.id()),
                "the selected offline profile stays selected");
        check(add(afterSignOut, "NewPlayer").kind().equals("offline"), "restart keeps offline creation available");
        afterSignOut.remove(offline.id());
        check(afterSignOut.get(offline.id()) == null, "offline profiles are removed only manually");

        // A launcher that never completed a Microsoft sign-in stays gated, even if metadata is edited by hand.
        Path freshHome = root.resolve("never-verified");
        AccountStore fresh = new AccountStore(freshHome, runner);
        check(!fresh.hasOwnedMinecraft(), "no sign-in, no marker");
        rejected(() -> add(fresh, "Nobody"), "fresh installation still needs the one-time verification");

        Path failureHome = root.resolve("storage-failure");
        AccountStore failing = new AccountStore(failureHome, runner);
        failing.putMicrosoft("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "Owner", "client", "refresh");
        AccountStore.Account failedOffline = add(failing, "LocalPlayer");
        failing.selectDefault(failedOffline.id());
        Path metadata = failureHome.resolve("accounts/accounts.json");
        byte[] previousMetadata = Files.readAllBytes(metadata);
        Files.delete(metadata);
        Files.createDirectory(metadata); // Force metadata replacement to fail after credentials are deleted.
        rejected(() -> failing.remove("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"), "sign-out reports storage failure");
        Files.delete(metadata);
        Files.write(metadata, previousMetadata);
        AccountStore recovered = new AccountStore(failureHome, runner);
        check(new MicrosoftAuthClient(recovered, failureHome).refresh(failedOffline.id()).username().equals("LocalPlayer"),
                "restart after a partial sign-out keeps the offline profile");
    }

    private static AccountStore.Account add(AccountStore store, String name) throws IOException {
        return store.putOffline(name);
    }

    @FunctionalInterface private interface Operation { void run() throws Exception; }
    private static void rejected(Operation action, String message) throws Exception {
        try { action.run(); } catch (IOException | IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
