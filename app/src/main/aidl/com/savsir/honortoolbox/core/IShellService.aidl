package com.savsir.honortoolbox.core;

/** Runs shell commands inside the Shizuku user service process (as shell or root). */
interface IShellService {
    /** Shizuku calls this to stop the service; the code is fixed by Shizuku. */
    void destroy() = 16777114;

    /** Runs `sh -c command`; returns { exit code, stdout, stderr }. Exit code -1 means a timeout. */
    String[] exec(String command, long timeoutMs) = 1;
}
