package com.xnotes.platform;

oneway interface ILeanWorkerCallback {
    void onState(String stateJson);
    void onMemory(String memoryJson);
    void onDefinition(String definitionJson);
}
