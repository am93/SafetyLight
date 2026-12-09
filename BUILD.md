# Building

Requirements: **JDK 17.0.x** (17 is the maximum), **Apache Maven 3.9.x** (3.9.11 used) and **Tycho 4.0.13** (pinned in the
root pom). Maven 3.10+ is not supported (Tycho 4.x does not work with maven-resolver 2.x) and Tycho 5 is not supported
(it needs JDK 21). The build downloads the Eclipse 2022-09 and Orbit 2022-09 p2 repositories from download.eclipse.org.

    # run from the repository root (the directory with pom.xml); check `java -version` = 17 and `mvn -version` = 3.9.x
    mvn -B clean verify
    tools/check-bytecode.sh        # all class files must be major version <= 61 (Java 17)

If JDK 17 is not the default, set `JAVA_HOME` for the command, for example (macOS, Homebrew)
`JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home mvn -B clean verify`.

Results: the p2 repository `SafetyLightRepository/target/repository` (category "SafetyLight") and its zip
`SafetyLightRepository/target/org.brlog.safetylight.repository-0.1.3-SNAPSHOT.zip`. CI republishes the repository as
`SafetyLight_<version>.zip`.
Install: Help > Install New Software > Add > Local... > `SafetyLightRepository/target/repository`, untick "Group items by
category", tick SafetyLight, restart. See README.md.

## Modules

| Module | Packaging | Purpose |
|---|---|---|
| `SafetyLightTarget` | eclipse-target-definition | Target platform: Eclipse 2022-09 (4.25) + Orbit 2022-09 JUnit 5 |
| `SafetyLight` | eclipse-plugin | Bundle `org.brlog.safetylight` |
| `SafetyLight.tests` | eclipse-test-plugin | Fragment `org.brlog.safetylight.tests` (JUnit 5, no UI harness) |
| `SafetyLightFeature` | eclipse-feature | `org.brlog.safetylight.feature` |
| `SafetyLightRepository` | eclipse-repository | p2 repo, `category.xml` |

## Java 17 rule

JDK 17 is the maximum: `java.release` = 17 in the root pom, bundles declare `JavaSE-17`, Tycho is pinned to 4.0.13, no
dependency or build plugin may need Java 18+. `JavaCompatibilityTest` asserts class file major <= 61 on shipped classes and
`tools/check-bytecode.sh` scans every class file and jar under `target/` (its source scan is heuristic and may report false
positives such as `String.repeat(int)`, which is Java 11; the compiler on JDK 17 is the authority).

## Tests

`SafetyLight.tests` runs under tycho-surefire (`useUIHarness=false`, `useUIThread=false`) during `mvn -B verify`. Test classes
must be named `*Test`. Only the SWT-free logic (and two static helpers of the UI package) is tested; the widgets,
toolbar contribution, view, preference page and the part/property listeners are compile-checked only. The 100k-parse test is a
sanity check with a generous bound, not a benchmark.

## Working in the Eclipse IDE (PDE)

No `.project`/`.classpath` files are committed. Create them with File > Import > Existing Maven Projects (m2e + Tycho
configurator), or set the target platform from `SafetyLightTarget/SafetyLight.target` first.
