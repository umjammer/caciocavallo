[![Release](https://jitpack.io/v/umjammer/caciocavallo.svg)](https://jitpack.io/#umjammer/caciocavallo)
[![Java CI](https://github.com/umjammer/caciocavallo/actions/workflows/maven.yml/badge.svg)](https://github.com/umjammer/caciocavallo/actions/workflows/maven.yml)
[![CodeQL](https://github.com/umjammer/caciocavallo/actions/workflows/codeql-analysis.yml/badge.svg)](https://github.com/umjammer/caciocavallo/actions/workflows/codeql-analysis.yml)
![Java](https://img.shields.io/badge/Java-25-b07219)

# Caciocavallo

<img alt="logo" src="doc/duke_caciocavallo.png" width="160" />

Portable GUI backends for OpenJDK

| name      | status | library                                                      | comment                             |
|-----------|:------:|--------------------------------------------------------------|-------------------------------------|
| sdl2      |   ✅️   | this                                                         |                                     |
| eschher   |   ✅️   | this, [classpath-esher](https://github.com/umjammer/classpath-escher) |                                     |
| web       |   🚫   | this                                                         | ~~what is the difference from html5?~~ ... same but uses jni |
| x11       |   🚫   | this                                                         | ~~what is the difference from escher?~~ ... same but uses jni |
| html5     |   ✅️   | [vavi-awt-html5](https://github.com/umjammer/vavi-awt-html5) |                                     |
| minecraft |        |                                                              |                                     |
| retroarch |        |                                                              |                                     |
| terminal  |   ✅️   | this, [jline](https://github.com/jline/jline3)               | kitty, sixel, iTerm2 graphics or half blocks |

## Install

- [maven](https://jitpack.io/#umjammer/caciocavallo)

## Usage

### run test

```shell
$ mvn -Dcacio.managed.background=#000000 \
    -Dswingset2.seconds=0 \
    -P native -pl cacio-sdl2 test
```

### run SwingSet2 on escher

needs an X server at `$DISPLAY` (XQuartz, Xvfb, ...) and
[classpath-escher](https://github.com/umjammer/classpath-escher) installed locally (`mvn install` there)

```shell
$ mvn -Descher.swingset2=true \
    -Dswingset2.seconds=0 \
    -pl cacio-escher test
```

### run SwingSet2 in a terminal

the screen goes out as kitty graphics (kitty, ghostty, WezTerm, iTerm2 3.5+), sixel (xterm -ti vt340, foot, mlterm...),
iTerm2 inline images, or unicode half blocks on anything else, picked by asking the terminal.
mouse comes back as SGR reports, in pixels where the terminal can (mode 1016), keys as escape sequences. ^C quits.

```shell
$ mvn -pl cacio-terminal -am package -DskipTests
$ cacio-terminal/bin/cacio-terminal -jar $JAVA_HOME/demo/jfc/SwingSet2/SwingSet2.jar
```

| property                    | default                        |                                                     |
|-----------------------------|--------------------------------|-----------------------------------------------------|
| `cacio.terminal.protocol`   | asked                          | `kitty`, `sixel`, `iterm2`, `blocks`                |
| `cacio.terminal.scale`      | `1`                            | terminal pixels per screen pixel, `2` on HiDPI      |
| `cacio.terminal.screensize` | the terminal's pixel size      | `WIDTHxHEIGHT`, scaled to fit                       |
| `cacio.terminal.cell`       | asked, else `8x16`             | `WIDTHxHEIGHT` of a cell for terminals that don't say |
| `cacio.terminal.fps`        | `30`                           |                                                     |
| `cacio.terminal.isig`       | `true`                         | `false` gives ^C ^Z ^\ to the application         |
| `cacio.terminal.log`        | `$TMPDIR/cacio-terminal.log`   | where the application's stdout/stderr go           |

pass them in `JAVA_OPTS`. `mvn -pl cacio-terminal test` runs SwingSet2 against an emulated kitty terminal and
leaves screenshots of what it showed in `cacio-terminal/target/`.

### test escher's robot, clipboard, cursors and drag and drop

these drive the pointer and the keyboard, so give them an X server of their own

```shell
$ Xvfb :77 -screen 0 1280x900x24 -nolisten tcp &
$ DISPLAY=:77 mvn -Descher.x11=true -Dtest=EscherFeaturesTest -pl cacio-escher test
```

## References

* https://github.com/CaciocavalloSilano/caciocavallo ... [vavi patched](https://github.com/umjammer/caciocavallo-silano) 🎯
* https://github.com/libsdl4j/libsdl4j
* https://jainja.thenesis.org/
* https://github.com/J-x-Z/cocoa-way (wayland for macos)

## TODO

- others

---

# [Original](https://web.archive.org/web/20211204191824/http://openjdk.java.net/projects/caciocavallo/)
 
 Portable GUI backends for OpenJDK

## Introduction

Caciocavallo - Portable GUI backends is one of the finalists of the
OpenJDK Innovators Challenge. As of March 17, 2008 (well, more or
less), Caciocavallo was selected as a finalist to the OpenJDK
challenge, so we even have a cool new website with nothing in it :)

http://openjdk.java.net/projects/caciocavallo/

Here is the mail with the original proposal:

http://mail.openjdk.java.net/pipermail/challenge-discuss/2008-March/000082.html

The project classified Bronze at the Challenge, giving us great honours and
proud :)

http://www.reuters.com/article/pressRelease/idUS134139+29-Sep-2008+BW20080929

You can find the interview with the original developes on this link:

http://mediacast.sun.com/users/robilad/media/daliboropenJDKwinners.ogg

The interview was conducted by a nice guy who's name is known by everyone in
the Free Java community, Dalibor Topic (robilad on IRC). Visit this link
for some other cool interviews:

http://robilad.livejournal.com/37607.html

A short presentation about Cacio was shoot at FOSDEM 2009 by Andrew John Hughes.
You can find it here:

http://www.jroller.com/neugens/entry/cacio_presentation_at_fosdem_2009

Good resource of information are the authors' blogs:

* http://kennke.org/blog/
* http://www.jroller.com/neugens
* http://weblogs.java.net/blog/thetan/

## Checkout the code

Ok, if you are reading this README chances are that you already got the sources
so you can skip this section.

In case you found this README somewhere else, the best way to get access
to the sources is to clone the main repository:

http://hg.openjdk.java.net/caciocavallo/ng/

Cacio used to have two repositories, so called internal (also called NG) and
external, as well as a number of patches we needed in order to make the project
work with OpenJDK; luckily these patches are all in the main OpenJDK
source tree now. All the repositories are not mantained anymore and are there
only for historical reasons (and because of the Challenge requirement,
of course).

Caciocavallo is no different than any other project in the OpenJDK forest, and
used Mercurial to manage it's sources. To get a fresh tree of sources just do:

$ hg clone http://hg.openjdk.java.net/caciocavallo/ng/ caciocavallo

If you don't specify the target directory it will create a default one called
ng, which is not really nice.

That's all for now, time to move on to...

## Build

Building Cacio requires OpenJDK7 or later, it will not work with any
previous release or alternative JDKs.

Caciocavallo utilizes Maven for the main modules. In the toplevel Cacio
directory simply type:

mvn clean install

This should compile Caciocavallo.

In order to build Cacio-web, you need an installation of Maven 2 (it will
not work with Maven3 ... yet). Go into the cacio-web subdirectory
and type:

mvn2 clean install

This should compile both the Java classes and native portions of Cacio-web.

The other, and as of now not supported, modules under the src/ directory utilize
Ant for building. Following is the old description of the Ant build process used
for those modules:

There is a build.properties file that needs tweaking with some paths, but this
file is tracked by Mercurial, so changing it will call for endless merge or
merge conflicts. As an alternative, you can create and edit user.properties in
the root directory of the project. This is handy because it's not tracked by
Mercurial.

Some of the interesting options are:

openjdk=/path/to/openjdk/build/
openjdk.src=/path/to/openjdk/sources
openjdk.build.generated.headers=/path/to/openjdk/generated/includes/

My file looks like:

openjdk=/home/neugens/work_space/netbeans/openjdk/build/linux-i586-debug
openjdk.src=/home/neugens/work_space/netbeans/openjdk
openjdk.build.generated.headers=/home/neugens/work_space/netbeans/openjdk/build/linux-i586-debug/tmp/

Just adjust with the correct paths on your configuration.

If you are not running under Linux, or you distribution uses some non
conventional paths (or for whatever other reason), you may need to change
this definition too:

sdl.include=/usr/include/SDL

This is needed only if you want to compile the libSDL backend.

To compile the native code, you need to provide ant with access to cpptasks:

http://ant-contrib.sourceforge.net/cpptasks/index.html

Something like:

CLASSPATH=/home/neugens/work_space/tools/cpptasks.jar ant compile

should do the trick.



## Caciocavallo-Web

Caciocavallo-Web is a caciocavallo implementation for displaying AWT/Swing
applications in a html5 capable browser, while the application is runing
on a server. Events are sent from the browser to the server, 
whereas the visual output is sent to the browser.

Dependencies:

* JsKeyLib: Caciocavallo-Web requires a LGPL2 licensed javascript library for decoding
keyboard events, which because of licensing constraints can't be contained
in the caciocavallo-repository.
The library can be downloaded from: 
http://sourceforge.net/p/jskeylib/home/Home/

* Jetty-7 http://download.eclipse.org/jetty/
If you intend to use the WebSocket backend, please use the latest 
version of Jetty-8. Caciocavallo-Web has been tested successfully with 
jetty-8.0.1 (jetty-8.0 has a bug in session-handling which causes memory leaks).

* JUnit4 for running the unit tests.

* KeyPoint png encoder (optional)
For transports using the png format, keypoint's png encoder provides better
performance and allows to adjust the compressionLevel.
To enable the keypoint png encoder, simply download the library-file 
http://93.83.133.214/cacioweb/keypoint_png.jar
and add it to your classpath. (source file named keypoint_png_src.tar.gz)


Building:

Unzip jetty, and adjust the following paths in user.properties:
web.jetty_lib_dir=/home/ce/Development/libs/jetty
web.servlet-api=/home/ce/Development/libs/jetty/servlet-api-2.5.jar
web.jskeylib=/home/ce/jskeylib-code
lib.junit=/home/ce/Development/libs/junit-4.8.2.jar

Use the following ant-task to build the server runtime: cacio.web.srv-runtime

To start the application, simply add the application you would like to run
to the classpath, add the native part to the java_library_path and start the server runtime:
java -cp cacio-web-runtime.jar:SwingSet2.jar:(keypoint_png.jar) 
-Djava.library.path=build/web/lib/ net.java.openjdk.cacio.server.CacioServer

and open the ApplicationStarter-Servlet using your Browser:
http://localhost:8080/SessionInitializer?cls=SwingSet2

It is also possible to specify a compression format, when starting 
an Application: http://localhost:8080/SessionInitializer?cls=SwingSet2&format=png

When using png-compression, the compression-level can be adjusted additionally:
http://localhost:8080/SessionInitializer?cls=SwingSet2&format=png&clevel=2
where cLevel can be an integer between 0 (no) and 9 (highest) compression.

TODO:

It's pretty much everything for now, but stay tuned for other cool
stuff :)

---

<sub>image designed by @umjammer, drawn by nano banana</sub>
