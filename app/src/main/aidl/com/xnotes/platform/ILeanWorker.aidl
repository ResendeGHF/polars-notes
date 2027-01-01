package com.xnotes.platform;

import com.xnotes.platform.ILeanWorkerCallback;

interface ILeanWorker {
    void setCallback(ILeanWorkerCallback callback);
    void start(String documentUri, String text, int line, int character, String mathlibLibPath, String mathlibSrcPath);
    void updateDocument(String text, int line, int character);
    void updateCursor(int line, int character);
    void requestDefinition(int line, int character);
    void close();
}
