package com.example.shizuku;

interface ICallSyncShizukuService {
    String runShellCommand(String command);
    void destroy();
}
