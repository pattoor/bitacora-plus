# Bitácora Multimedia — imagen de build reproducible.
# Versiones fijadas según docs/BUILD_RELEASE_TEST.md:
#   JDK 17, Gradle 8.9 (wrapper), compile/target SDK 35, min SDK 29,
#   build-tools 35.0.0, cmdline-tools 11076708.
#
# El SDK "cocinado" en la imagen se copia al primer arranque dentro del
# volumen `android-sdk-cache` montado en ANDROID_HOME (ver docker-compose.yml),
# de modo que las descargas del SDK sobreviven entre contenedores.

FROM eclipse-temurin:17-jdk-jammy@sha256:060834edc890c9bce62bb27478ef17db3ffade71475e45bea3dd73e137f517cf

# RUN con tuberías usa bash con pipefail (hadolint DL4006).
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

# ---------- Argumentos fijados (no usar "latest" aquí) ----------
ARG CMDLINE_TOOLS_VERSION=11076708
# sha256 de commandlinetools-linux-11076708_latest.zip, verificado en build.
ARG CMDLINE_TOOLS_SHA256=2d2d50857e4eb553af5a6dc3ad507a17adf43d115264b1afc116f95c92e5e258
ARG ANDROID_BUILD_TOOLS_VERSION=35.0.0
ARG ANDROID_PLATFORM_VERSION=android-35

# ---------- Entorno ----------
ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/opt/gradle \
    ANDROID_BUILD_TOOLS=${ANDROID_BUILD_TOOLS_VERSION} \
    ANDROID_PLATFORM=${ANDROID_PLATFORM_VERSION} \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8

# ---------- Dependencias del sistema (mínimas) ----------
# DL3008: no se fijan versiones de paquetes apt porque el repositorio de Ubuntu
# es mutable y el pin real de la base es el digest de la imagen; los componentes
# críticos (cmdline-tools) sí están fijados y verificados por SHA-256.
# hadolint ignore=DL3008
RUN set -eux; \
    apt-get update; \
    apt-get install -y --no-install-recommends \
      ca-certificates curl unzip git; \
    rm -rf /var/lib/apt/lists/*

# ---------- cmdline-tools fijados y verificados por SHA-256 ----------
RUN set -eux; \
    curl -fsSL -o /tmp/commandlinetools.zip \
      "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_VERSION}_latest.zip"; \
    echo "${CMDLINE_TOOLS_SHA256}  /tmp/commandlinetools.zip" | sha256sum -c -; \
    mkdir -p /opt/android-sdk-baked/cmdline-tools; \
    unzip -q /tmp/commandlinetools.zip -d /tmp/commandlinetools; \
    mv /tmp/commandlinetools/cmdline-tools /opt/android-sdk-baked/cmdline-tools/latest; \
    rm -rf /tmp/commandlinetools.zip /tmp/commandlinetools

# ---------- Licencias pre-aceptadas (hashes oficiales del SDK) ----------
RUN set -eux; \
    mkdir -p /opt/android-sdk-baked/licenses; \
    echo "24333f8a63b6825ea9c5514f83c2829b004d1fee" \
      > /opt/android-sdk-baked/licenses/android-sdk-license; \
    echo "d56f5187479451eabf01fb78af6dfcb131a6481e" \
      >> /opt/android-sdk-baked/licenses/android-sdk-license; \
    echo "8933bad161af4178b1185d1a37fbf41ea5269c55" \
      >> /opt/android-sdk-baked/licenses/android-sdk-license; \
    echo "84831b9409646a918e30568bab4c9dd1" \
      > /opt/android-sdk-baked/licenses/android-sdk-preview-license

# ---------- Entrypoint que bootea el SDK en el volumen de caché ----------
COPY scripts/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

WORKDIR /work

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
CMD ["./gradlew", "--version"]
