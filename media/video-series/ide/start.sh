#!/bin/bash
# Inside the container: a virtual screen, a window manager and the IDE, light and with nothing popping up.
export DISPLAY=:99 HOME=/work/home JAVA_HOME=/opt/java/openjdk
export PATH=/maven/bin:$JAVA_HOME/bin:$PATH XCURSOR_THEME=Adwaita XCURSOR_SIZE=32
mkdir -p "$HOME"/{config/options,.m2,.config/openbox,.icons/default}
printf '[Icon Theme]\nInherits=Adwaita\n' > "$HOME/.icons/default/index.theme"
# the terminal: Maven works offline with the given repository, and every prompt is noted down so that the script knows a command ended
cat > "$HOME/.bashrc" <<P
PS1="\[\e[1;34m\]\W\[\e[0m\] \$ "
PROMPT_COMMAND='echo prompt >> /work/shell.log'
export JAVA_HOME=$JAVA_HOME PATH=$PATH
export MAVEN_ARGS="-o -Dmaven.repo.local=/m2 -Dmaven.repo.local.tail=${TAILS:-/m2-tail} --no-transfer-progress"
export MAVEN_OPTS="$(for p in api code file main parser tree util; do printf -- '--add-exports jdk.compiler/com.sun.tools.javac.%s=ALL-UNNAMED ' $p; done)"
P
export SHELL=/bin/bash; rm -f /work/shell.log
# the window has no frame: what is seen is the IDE
cat > "$HOME/.config/openbox/rc.xml" <<P
<?xml version="1.0"?><openbox_config xmlns="http://openbox.org/3.4/rc"><applications>
<application class="jetbrains-*" type="normal"><decor>no</decor><maximized>yes</maximized></application></applications></openbox_config>
P
O=$HOME/config/options
echo '<application><component name="LafManager"><laf themeId="ExperimentalLight"/></component></application>' > $O/laf.xml
echo '<application><component name="EditorColorsManagerImpl"><global_color_scheme name="Light"/></component></application>' > $O/colors.scheme.xml
echo '<application><component name="DefaultFont"><option name="VERSION" value="1"/><option name="FONT_SIZE" value="17"/><option name="FONT_SIZE_2D" value="17.0"/><option name="LINE_SPACING" value="1.2"/></component></application>' > $O/editor-font.xml
echo '<application><component name="TerminalFontOptions"><option name="VERSION" value="1"/><option name="FONT_SIZE" value="17"/><option name="FONT_SIZE_2D" value="17.0"/></component></application>' > $O/terminal-font.xml
echo '<application><component name="GeneralSettings"><option name="showTipsOnStartup" value="false"/><option name="confirmExit" value="false"/></component></application>' > $O/ide.general.xml
echo '<application><component name="NotificationConfiguration"><option name="SHOW_BALLOONS" value="false"/></component></application>' > $O/notifications.xml
echo '<application><component name="EditorSettings"><option name="USE_SOFT_WRAPS" value="MAIN_EDITOR"/><option name="SOFT_WRAP_FILE_MASKS" value="*"/></component></application>' > $O/editor.xml
# the project's Java, so that no banner asks for it
echo '<application><component name="ProjectJdkTable"><jdk version="2"><name value="21"/><type value="JavaSDK"/><version value="java version &quot;21&quot;"/><homePath value="'$JAVA_HOME'"/><roots><annotationsPath><root type="composite"/></annotationsPath><classPath><root type="composite"><root url="jrt://'$JAVA_HOME'!/java.base" type="simple"/></root></classPath><javadocPath><root type="composite"/></javadocPath><sourcePath><root type="composite"/></sourcePath></roots><additional/></jdk></component></application>' > $O/jdk.table.xml
mkdir -p "$1/.idea"; [ -e "$1/.idea/misc.xml" ] || echo '<project version="4"><component name="ProjectRootManager" version="2" languageLevel="JDK_21" default="true" project-jdk-name="21" project-jdk-type="JavaSDK"/></project>' > "$1/.idea/misc.xml"
cat > /work/idea.properties <<P
idea.config.path=$HOME/config
idea.system.path=$HOME/system
idea.plugins.path=/work/plugins
idea.log.path=$HOME/log
P
cat > /work/idea.vmoptions <<P
-Xmx3g
-Dsun.java2d.uiScale.enabled=false
-Dide.ui.scale=${SCALE:-1.25}
-Dide.browser.jcef.extra.args=--force-device-scale-factor=${SCALE:-1.25}
-Didea.trust.all.projects=true
-Dide.browser.jcef.debug.port=9222
-Didea.initially.ask.config=never
-Djb.consents.confirmation.enabled=false
-Djb.privacy.policy.text=<!--999.999-->
-Dide.show.tips.on.startup.default.value=false
-Dide.browser.jcef.sandbox.enable=false
-Dexternal.system.auto.import.disabled=true
-Dnosplash=true
-Dide.mac.file.chooser.native=false
P
Xvfb :99 -screen 0 1920x1080x24 -ac +extension XFIXES & sleep 1
openbox & sleep 0.5; xset r off; xsetroot -cursor_name left_ptr
socat TCP-LISTEN:9333,fork,reuseaddr TCP:127.0.0.1:9222 &
IDEA_PROPERTIES=/work/idea.properties IDEA_VM_OPTIONS=/work/idea.vmoptions exec /idea/bin/idea "$@"
