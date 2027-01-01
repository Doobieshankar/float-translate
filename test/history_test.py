# Runs the SQL in History.java against SQLite, which is also what Android uses.
import pathlib
import re
import sqlite3

source = (pathlib.Path(__file__).parent / "../src/app/floattranslate/History.java").read_text()
sql = {name: "".join(re.findall(r'"([^"]*)"', value))
       for name, value in re.findall(r"static final String (\w+) = (.*?);", source, re.S)}
db = sqlite3.connect(":memory:")
for name in ("CREATE", "INDEX_MESSAGE", "INDEX_COPIED"):
    db.execute(sql[name])


def run(name, *values):
    return [row[-1] for row in db.execute(sql[name], values)]


def add(message, source="kn", copied=""):
    db.execute("INSERT INTO messages (message, source, target, copied, entry) VALUES (?, ?, 'ta', ?, ?)",
               (message, source, copied, message + "|" + copied))


for i in range(1, 26):
    add(f"m{i}")
add("m5", copied="ok naanu maadtheeni")
add("hola", source="es")

assert int(re.search(r"PAGE = (\d+)", source)[1]) == 10
pages = [run("ON_PAGE", str(first)) for first in (0, 10, 20, 30)]  # Android binds values as text
assert [len(page) for page in pages] == [10, 10, 7, 0], pages
assert pages[0][0] == "hola|" and pages[2][-1] == "m1|", "newest first, nothing dropped"
assert run("BY_MESSAGE", "m5", "kn", "ta") == ["m5|ok naanu maadtheeni"], "the newest translation of a message"
assert run("BY_MESSAGE", "m5", "kn", "en") == [], "another language is translated afresh"
assert run("BY_COPIED", "ok naanu maadtheeni") == ["m5|ok naanu maadtheeni"], "my copied reply opens its message"
assert run("FRIEND_MESSAGES", "kn", "m5") == [f"m{i}" for i in range(25, 15, -1)], "newest 10 in this language"
assert run("MY_REPLIES", "kn", "") == ["ok naanu maadtheeni"], "only real replies are samples"
print("History ok")
