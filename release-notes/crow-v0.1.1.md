0.1.1 makes signing in actually do something. Until now the app only believed an OAuth token: sign in with Google's own page — the route most people take — and the pull that fills subscriptions, likes and history never started, so the app looked signed out everywhere it mattered.

**Fixes**

- Signing in with Google's page now syncs: the session it leaves behind is the credential, and subscriptions, liked videos and watch history are read with it into the app's own stores.
- A like now reaches the account on either sign-in route, not only when a token exists.
- The account row shows your channel's name instead of "YouTube web session".
- The pull goes to YouTube proper, where those lists live, rather than to the music endpoint.

**Still open**

- Comments are not there yet — upstream Flow has no comments screen and Crow has not added one.

Signed with the same key as 0.1.0, so it installs straight over it.
