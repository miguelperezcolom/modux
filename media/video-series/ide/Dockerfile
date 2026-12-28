# IntelliJ on a virtual screen, with a mouse of its own and a camera: nothing shows on your desktop.
FROM eclipse-temurin:21-jdk-noble
RUN apt-get update && apt-get install -y --no-install-recommends xvfb openbox xdotool imagemagick socat git ffmpeg maven \
 adwaita-icon-theme x11-xserver-utils libxcursor1 fonts-dejavu-core fonts-inter fonts-jetbrains-mono fonts-noto-color-emoji \
 libxtst6 libxi6 libxrender1 libfreetype6 fontconfig libnss3 libnspr4 libatk1.0-0t64 libatk-bridge2.0-0t64 \
 libcups2t64 libdrm2 libxkbcommon0 libxcomposite1 libxdamage1 libxrandr2 libgbm1 libpango-1.0-0 libcairo2 libasound2t64 libxshmfence1 \
 && rm -rf /var/lib/apt/lists/*
# run.sh runs it as whoever films; this is for whoever starts it by hand
USER 1000
