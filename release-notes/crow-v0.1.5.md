# Crow 0.1.5

Sign-in had two things wrong with it, and both were mine.

The first is the message. Tapping **Sync from account** right after signing in said
"nothing fetched". That line was not a failure — it was the thirty-minute window between pulls
answering instead of the tap. A tap is someone asking, so it always pulls now, and the window is
only mentioned when the app syncs on its own.

The second is that signing in did not pull anything until you went and asked. It does now: the
account's subscriptions, likes and history land as soon as the session does.

If YouTube turns a session down — expired cookies, a password changed elsewhere — the app says
that, instead of showing an empty library and leaving you to guess.

**Switch account** is new. It sits under the Google account rows and opens Google's own account
chooser, so another account is one tap away without signing the first one out first. The row up
top now shows the account's name and email instead of "YouTube web session".
