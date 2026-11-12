# Combined plugin runtime check

This smoke check builds and tests each Gradle plugin in a direct subfolder of the workspace, then starts them together on an isolated Paper server. A project is discovered when `src/main/resources` contains `plugin.yml` or `paper-plugin.yml`. New projects following that layout are included automatically.

The check requires PowerShell, Java 25, Gradle 9.2.1 or newer, and a compatible Paper server JAR. Put Java and Gradle on `PATH`, or provide their executable paths with `-JavaExecutable` and `-GradleExecutable`.
Gradle also needs `JAVA_HOME` or a Java 25 executable on `PATH`; `-JavaExecutable` only selects the Java used to launch Paper.

Read and accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) before running:

```powershell
.\runtime-check\check.ps1 -PaperJar "D:\path\to\paper-26.3.jar" -AcceptEula
```

The check verifies that Paper reaches its ready message, every discovered plugin enables, none disables during startup, no error-level messages appear during startup or shutdown, and the server shuts down cleanly. The temporary server binds only to localhost on an automatically assigned port, uses offline mode, and is deleted after success. On failure its path is printed and its files and `console.log` are retained for diagnosis. Increase the startup limit with `-TimeoutSeconds 300` if necessary.

The check does not exercise gameplay or player commands and does not install optional integrations such as Vault, PlaceholderAPI, or BetterGUI. Provide a Paper version compatible with all plugins; the check does not download one.
