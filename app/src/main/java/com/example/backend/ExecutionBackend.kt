package com.example.backend

import java.io.File

enum class ExecutionBackendKind(val displayName: String, val isRootPrivilegeReal: Boolean) {
    CHROOT("CHROOT (Real Root)", true),
    PROOT("PROOT (Unprivileged Userspace)", false),
    ANDROID_SU("Android Root Shell (su)", true),
    UNAVAILABLE("Unavailable", false)
}

enum class TerminalProfile(
    val id: String,
    val title: String,
    val privilegeBadge: String,
    val isRootInsideUbuntu: Boolean,
    val isAndroidRootShell: Boolean
) {
    UBUNTU_USER(
        id = "ubuntu_user",
        title = "Ubuntu User",
        privilegeBadge = "UID 1000 • Normal User",
        isRootInsideUbuntu = false,
        isAndroidRootShell = false
    ),
    UBUNTU_ROOT(
        id = "ubuntu_root",
        title = "Ubuntu Root",
        privilegeBadge = "UID 0 • Ubuntu Root",
        isRootInsideUbuntu = true,
        isAndroidRootShell = false
    ),
    ANDROID_ROOT(
        id = "android_root",
        title = "Android Root Shell",
        privilegeBadge = "Android UID 0 • su",
        isRootInsideUbuntu = false,
        isAndroidRootShell = true
    )
}

data class BackendEnvironment(
    val rootfsDir: File,
    val linuxUsername: String,
    val httpProxy: String,
    val httpsProxy: String,
    val noProxy: String,
    val extraEnv: Map<String, String> = emptyMap(),
    val cols: Int = 80,
    val rows: Int = 24
)

data class BackendAvailability(
    val selectedKind: ExecutionBackendKind,
    val chrootReady: Boolean,
    val prootReady: Boolean,
    val prootBinaryPath: String?,
    val diagnosticMessage: String
)

data class CommandExecutionResult(
    val exitCode: Int,
    val output: String,
    val backendUsed: ExecutionBackendKind
)

interface LinuxExecutionBackend {
    val kind: ExecutionBackendKind
    fun startInteractiveShell(
        profile: TerminalProfile,
        env: BackendEnvironment
    ): Result<Process>

    suspend fun runCommand(
        command: String,
        asRoot: Boolean,
        env: BackendEnvironment,
        onOutputLine: (String) -> Unit = {}
    ): Result<CommandExecutionResult>
}
