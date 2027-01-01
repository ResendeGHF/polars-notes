package com.xnotes.python;

/** Binder surface of the isolated :python process. All payloads are the kernel's JSON strings. */
interface IPythonWorker {
    /** Returns an empty string on success, or an error message. */
    String start(String configDir, String cacheDir, String packagesDir);
    void setMemoryLimit(int softMb, int hardMb);
    String reloadPackages(String packagesDir);
    String execute(String sessionId, String code, String sandboxPath);
    boolean cancel(String sessionId);
    String reset(String sessionId, String sandboxPath);
    String drop(String sessionId);
    String shutdown();
    String memory();
    void ping();
}
