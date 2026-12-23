package legend.core;

import javax.annotation.Nullable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The version of a published release. Missing parts count as 0, so 2.0 and 2.0.0 are the same version. */
public record ReleaseVersion(int major, int minor, int patch) implements Comparable<ReleaseVersion> {
  private static final Pattern PATTERN = Pattern.compile("(?:release-)?(\\d{1,6})\\.(\\d{1,6})(?:\\.(\\d{1,6}))?");

  /** @return null when the tag or version isn't a plain version number, such as a test build */
  @Nullable
  public static ReleaseVersion parse(final String tagOrVersion) {
    final Matcher matcher = PATTERN.matcher(tagOrVersion);
    if(!matcher.matches()) {
      return null;
    }

    final String patch = matcher.group(3);
    return new ReleaseVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), patch == null ? 0 : Integer.parseInt(patch));
  }

  /**
   * Whether the release with this tag is newer than an installed version. Dates can't answer this, because
   * GitHub changes the date of a release whenever its page or files are edited.
   */
  public static boolean isNewer(final String tag, final String installedVersion) {
    final ReleaseVersion release = tag.startsWith("release-") ? parse(tag) : null;
    final ReleaseVersion installed = parse(installedVersion);
    return release != null && installed != null && release.compareTo(installed) > 0;
  }

  @Override
  public int compareTo(final ReleaseVersion other) {
    if(this.major != other.major) {
      return Integer.compare(this.major, other.major);
    }

    if(this.minor != other.minor) {
      return Integer.compare(this.minor, other.minor);
    }

    return Integer.compare(this.patch, other.patch);
  }
}
