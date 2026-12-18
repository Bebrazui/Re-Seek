package com.example.deepseekclient.shizuku;

interface IShizukuShellService {
    String exec(String command, int timeoutSec) = 1;
    void destroy() = 16777114;
}
