# POH API

Detects what is built in your player-owned house and shares it with other RuneLite plugins.
There is nothing to set up: install it and visit your own house once.

- Detects your house location, teleports, pool, altars, and skilling and storage furniture.
- Remembers the result for each account.
- Shows a chat reminder at login until you have visited your house. You can turn this off in the settings.
- Only saves your own house, never one you visit.
- While you are in someone else's house, other plugins can also learn what is built there and point at it. It is forgotten when you leave.
- Can outline, point at or show a path to something in your house, or in one you visit, when another plugin asks, and show which teleport to choose there. You can turn this off in the settings.
- Sends nothing over the network.

**Plugin authors:** see [API.md](API.md).

## Development

Requires JDK 11.

```bash
JAVA_HOME=/usr/lib/jvm/java-11-openjdk ./gradlew run
```
