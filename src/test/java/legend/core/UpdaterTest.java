package legend.core;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class UpdaterTest {
  /** The same fields that GitHub's release list has */
  private static JSONObject release(final String tag, final String updatedAt) {
    return new JSONObject()
      .put("tag_name", tag)
      .put("html_url", "https://github.com/qmqz/Limitless-Dragoon/releases/tag/" + tag)
      .put("created_at", "2026-12-22T00:00:00Z")
      .put("published_at", "2026-12-22T00:00:00Z")
      .put("updated_at", updatedAt)
      .put("draft", false)
      .put("prerelease", false)
      .put("assets", new JSONArray().put(new JSONObject()
        .put("name", "Limitless_Dragoon_Windows.zip")
        .put("browser_download_url", "https://github.com/qmqz/Limitless-Dragoon/releases/download/" + tag + "/Limitless_Dragoon_Windows.zip")
      ));
  }

  /** The offered tag, which must not depend on the order GitHub lists the releases in */
  private static String offered(final String installedVersion, final JSONObject... releases) {
    final List<Updater.Release> parsed = new ArrayList<>(Updater.parseReleases(new JSONArray(List.of(releases))));
    assertEquals(releases.length, parsed.size());

    final Updater.Release update = Updater.findUpdate(parsed, installedVersion);
    Collections.reverse(parsed);
    final Updater.Release reversed = Updater.findUpdate(parsed, installedVersion);
    assertEquals(update, reversed);
    return update == null ? null : update.tag;
  }

  @Test
  void doesNotOfferTheInstalledVersionWhenItsPageWasEditedAfterTheBuild() {
    assertNull(offered("2.0", release("release-2.0", "2099-01-01T00:00:00Z")));
    assertNull(offered("2.0.1", release("release-2.0.1", "2099-01-01T00:00:00Z"), release("release-2.0", "2026-12-23T15:06:51Z")));
    assertNull(offered("2.0", release("release-2.0.0", "2099-01-01T00:00:00Z")));
    assertNull(offered("2.0.0", release("release-2.0", "2099-01-01T00:00:00Z")));
  }

  @Test
  void neverOffersAnOlderReleaseThatWasEditedLater() {
    final JSONObject edited = release("release-1.0.8", "2099-01-01T00:00:00Z");
    assertNull(offered("2.0", edited, release("release-2.0", "2026-12-23T15:06:51Z")));
    assertEquals("release-2.0.1", offered("2.0", edited, release("release-2.0", "2026-12-23T15:06:51Z"), release("release-2.0.1", "2026-12-23T18:00:00Z")));
  }

  @Test
  void offersTheHighestNewerVersion() {
    final JSONObject v108 = release("release-1.0.8", "2026-12-23T07:18:15Z");
    final JSONObject v20 = release("release-2.0", "2026-12-23T15:06:51Z");
    final JSONObject v201 = release("release-2.0.1", "2026-12-23T18:00:00Z");
    assertEquals("release-2.0.1", offered("2.0", v108, v20, v201));
    assertEquals("release-2.0.1", offered("1.0.8", v108, v20, v201));

    // Compared as numbers, not as text
    final JSONObject v209 = release("release-2.0.9", "2099-01-01T00:00:00Z");
    final JSONObject v2010 = release("release-2.0.10", "2027-01-01T00:00:00Z");
    assertEquals("release-2.0.10", offered("2.0.9", v209, v2010));
    assertEquals("release-2.0.10", offered("2.0.1", v209, v2010));
    assertNull(offered("2.0.10", v209, v2010));
    assertEquals("release-10.0", offered("2.9", release("release-10.0", "2027-01-01T00:00:00Z")));
  }

  @Test
  void ignoresTagsThatAreNotReleaseVersions() {
    final String date = "2099-01-01T00:00:00Z";
    final JSONObject[] odd = {
      release("release-beta", date),
      release("release-", date),
      release("release-3", date),
      release("release-3.0-rc1", date),
      release("release-3.0.0.1", date),
      release("release-99999999999999999999.0", date),
      release("release--3.0", date),
      release("devbuild", date),
      release("v2.1", date),
      release("9.9", date),
      release("", date),
    };
    assertNull(offered("2.0", odd));

    final List<JSONObject> withUpdate = new ArrayList<>(List.of(odd));
    withUpdate.add(release("release-2.0.1", "2026-12-23T18:00:00Z"));
    assertEquals("release-2.0.1", offered("2.0", withUpdate.toArray(JSONObject[]::new)));

    assertNull(offered("not a version", release("release-2.0.1", date)));
    assertNull(offered("2.0"));
  }

  /** If this version stops being a plain number, players would silently stop hearing about updates */
  @Test
  void theVersionOfThisBuildCanBeCompared() {
    assertNotNull(ReleaseVersion.parse(Version.GAME_VERSION));
    assertEquals("release-999.0", offered(Version.GAME_VERSION, release("release-999.0", "2020-01-01T00:00:00Z")));
  }
}
