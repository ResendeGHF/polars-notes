# syntax=docker/dockerfile:1

# Android toolchain image for building Polars without installing the SDK/NDK on the host.
# The repository is bind-mounted at /workspace by docker-compose.yml; source and credentials
# are never copied into the image.
FROM eclipse-temurin:21-jdk-jammy

ARG ANDROID_PLATFORM=36
ARG ANDROID_BUILD_TOOLS=35.0.0
ARG ANDROID_NDK_VERSION=27.0.12077973
ARG ANDROID_CMAKE_VERSION=3.22.1
ARG ANDROID_CMD_TOOLS_URL=https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip
ARG ANDROID_CMD_TOOLS_SHA1=004febf4fc1c08a429c3a8bb9811ce5b48c69652
ARG USER_UID=1000
ARG USER_GID=1000

ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/home/builder/.gradle \
    HOME=/home/builder \
    PATH=/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:${PATH}

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl unzip \
    && rm -rf /var/lib/apt/lists/*

RUN set -eux; \
    mkdir -p "${ANDROID_SDK_ROOT}/cmdline-tools"; \
    curl -fsSL "${ANDROID_CMD_TOOLS_URL}" -o /tmp/cmdline-tools.zip; \
    echo "${ANDROID_CMD_TOOLS_SHA1}  /tmp/cmdline-tools.zip" | sha1sum -c -; \
    unzip -q /tmp/cmdline-tools.zip -d /tmp/cmdline-tools; \
    mv /tmp/cmdline-tools/cmdline-tools "${ANDROID_SDK_ROOT}/cmdline-tools/latest"; \
    rm -rf /tmp/cmdline-tools /tmp/cmdline-tools.zip

RUN set -eux; \
    yes | sdkmanager --sdk_root="${ANDROID_SDK_ROOT}" --licenses >/dev/null; \
    sdkmanager --sdk_root="${ANDROID_SDK_ROOT}" --install \
        "platform-tools" \
        "platforms;android-${ANDROID_PLATFORM}" \
        "build-tools;${ANDROID_BUILD_TOOLS}" \
        "ndk;${ANDROID_NDK_VERSION}" \
        "cmake;${ANDROID_CMAKE_VERSION}"; \
    rm -rf "${ANDROID_SDK_ROOT}/.temp"

# sdkmanager extracts some executables without world access; CI and callers may run the
# container under a different UID, so make the toolchain readable/executable.
RUN set -eux; \
    if ! getent group "${USER_GID}" >/dev/null; then groupadd --gid "${USER_GID}" builder; fi; \
    if ! getent passwd "${USER_UID}" >/dev/null; then \
        useradd --uid "${USER_UID}" --gid "${USER_GID}" --home-dir /home/builder --create-home --shell /bin/bash builder; \
    fi; \
    mkdir -p /home/builder/.gradle /workspace; \
    chown -R "${USER_UID}:${USER_GID}" /home/builder /workspace; \
    chmod -R a+rX /opt/android-sdk

USER ${USER_UID}:${USER_GID}
WORKDIR /workspace

CMD ["./gradlew", ":app:assembleDebug", "--console=plain"]
