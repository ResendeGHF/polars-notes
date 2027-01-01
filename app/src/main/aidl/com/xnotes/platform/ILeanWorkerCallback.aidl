package com.xnotes.platform;

oneway interface ILeanWorkerCallback {
    void onState(String stateJson);
}
