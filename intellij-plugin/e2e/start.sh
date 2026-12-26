#!/bin/bash
# Inside the container: a virtual screen, a window manager and the IDE.
export DISPLAY=:99 HOME=/work/home
Xvfb :99 -screen 0 1680x1050x24 & sleep 1; openbox &
cat > /work/idea.properties <<P
idea.config.path=/work/home/config
idea.system.path=/work/home/system
idea.plugins.path=/work/plugins
idea.log.path=/work/home/log
P
cat > /work/idea.vmoptions <<P
-Xmx2g
-Didea.trust.all.projects=true
-Dide.browser.jcef.debug.port=9222
-Didea.initially.ask.config=never
-Djb.consents.confirmation.enabled=false
-Djb.privacy.policy.text=<!--999.999-->
-Dide.show.tips.on.startup.default.value=false
-Dide.browser.jcef.sandbox.enable=false
P
# Chromium only listens on the container's own localhost
socat TCP-LISTEN:9333,fork,reuseaddr TCP:127.0.0.1:9222 &
IDEA_PROPERTIES=/work/idea.properties IDEA_VM_OPTIONS=/work/idea.vmoptions exec /idea/bin/idea.sh "$@"
