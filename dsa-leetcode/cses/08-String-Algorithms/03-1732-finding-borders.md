# 03. Finding Borders

> **CSES 1732** · [Task page](https://cses.fi/problemset/task/1732)
> **Difficulty** ★★★☆☆ · **Pattern** KMP failure-link chain
> **LeetCode cousin** Longest Happy Prefix (LC 1392) — the first link
> **Harness** FastIO required

---

## 1. The problem

A **border** of a string is a proper prefix that is also a suffix — it
must be shorter than the whole string, and the empty string does not
count. Print the lengths of **all** borders, in increasing order.

**Input.** One line: the string, length `n`, characters `a … z`.

**Output.** The border lengths in increasing order, space-separated on
one line. If there are none, the line is empty.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, string length | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a … z` only |
| Answers printed | up to `n − 1` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
abcababcab

Output
2 5
```

`ab` sits at both ends, and so does `abcab`. Nothing else does: `a`
is a prefix but the string ends in `b`, and length 8 would force
`abcababc` to equal `ababcab` + one more character.

---

## 2. What is really being asked

**This is `pi[n−1]` and everything it points at.** File `02` built the
KMP failure function, where `pi[i]` is the length of the longest border
of the prefix `s[0 … i]`. So `pi[n−1]` is already the longest border of
the whole string. The only question left is how to get the shorter
ones.

**The answer is that borders nest.** If `b` is a border of `s` shorter
than the longest border `B`, then `b` is a prefix of `B` and also a
suffix of `B` — so `b` is a border of `B`. Every border is reachable by
repeatedly taking "the longest border of what I have".

**So the answer set is a chain, not a search.** Start at `pi[n−1]`,
then jump to `pi[that − 1]`, and keep going until you hit `0`. Those
values, reversed, are the output. This is a walk up the **suffix-link
tree** of the KMP automaton, from the accepting state to the root.

**The chain is short and always terminates** because `pi[b−1] < b`
strictly: the longest border of a length-`b` string is at most `b − 1`.

---

## 3. Brute force

**The honest first idea:** for each length `L = 1 … n − 1`, compare
`s[0 … L−1]` against `s[n−L … n−1]` character by character and print
`L` if they agree.

**Cost.** Time `O(n²)`, space `O(1)`.

```
lengths tried  = n − 1 ≈ 10⁶
chars compared = up to L each, Σ L ≈ n²/2 = 5 × 10¹¹
Java ≈ 10⁸ ops/s  ⇒  ~5000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** checking every candidate length costs on average half a
string each, and half a million lengths times half a million characters
is five hundred billion comparisons.

- the all-`a` string is the worst case *and* the largest output: every
  length from 1 to `n − 1` is a border, so `n − 1` numbers are printed
- `s.substring(...).equals(...)` makes it worse — it allocates two
  fresh arrays per candidate on top of the comparisons

---

## 4. Optimal approach

Build `pi` once, then follow the links.

```
   i =  0  1  2  3  4  5  6  7  8  9
   s =  a  b  c  a  b  a  b  c  a  b
        └──── 5 ────┘
                       └──── 5 ────┘
        └──┘                    └──┘   ← 2, a border of the 5
```

**Read it as:** `abcab` is both the first five and the last five
characters; inside *that* string, `ab` is both the first two and the
last two — so 2 is a border of the border, and therefore of `s`.

The links, read off the `pi` array `[0,0,0,1,2,1,2,3,4,5]`:

```
      pi[9]=5        pi[4]=2        pi[1]=0
   10 ────────▶  5 ────────▶  2 ────────▶  0
  whole        border       border       stop
```

**The steps.**

1. Read `s` into a `byte[]`, length `n`.
2. Build `pi` with the standard KMP loop (file `02`, §4): for
   `i = 1 … n−1`, take `j = pi[i−1]`, fall back while
   `j > 0 && s[i] != s[j]`, advance `j` on a match, store `pi[i] = j`.
3. Walk `b = pi[n−1]`, then `b = pi[b−1]`, pushing each `b > 0` into an
   `int[]`. The values come out strictly decreasing.
4. Print that array **in reverse** — it is already sorted descending,
   so no sort is needed.

**Invariant.** The set of borders of `s` is exactly the set of values
visited by the chain `pi[n−1] → pi[pi[n−1]−1] → …`. Proof in two
directions: every visited value is a border by definition of `pi`; and
any border `b` is a prefix and suffix of the longest border `B`, hence
a border of `B`, so induction on `b` places it on the chain.

**Why the chain cannot be long enough to matter.** Each step strictly
decreases `b`, so the walk is `O(n)` steps in the absolute worst case —
which is also exactly the case where the output has `n − 1` numbers.
You never pay more walking than you pay printing.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = io.nextBytes();
        int n = s.length;

        int[] pi = new int[n];            // pi[i] = longest border
        for (int i = 1; i < n; i++) {     //         of s[0..i]
            int j = pi[i - 1];
            while (j > 0 && s[i] != s[j]) j = pi[j - 1];
            if (s[i] == s[j]) j++;
            pi[i] = j;
        }

        int[] out = new int[n];           // borders, longest first
        int cnt = 0;
        for (int b = pi[n - 1]; b > 0; b = pi[b - 1]) out[cnt++] = b;

        for (int i = cnt - 1; i >= 0; i--) {
            io.print(out[i]);
            if (i > 0) io.print(' ');
        }
        io.println();                     // empty line when cnt = 0
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder(1 << 16);

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        // token straight into bytes - no String at n = 10^6
        byte[] nextBytes() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            byte[] a = new byte[1 << 4];
            int sz = 0;
            while (c > ' ') {
                if (sz == a.length) a = Arrays.copyOf(a, sz << 1);
                a[sz++] = (byte) c;
                c = read();
            }
            return Arrays.copyOf(a, sz);
        }

        void print(int x)  { sb.append(x); }   // no boxing
        void print(char c) { sb.append(c); }
        void println()     { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Compare every length | `O(n²)` | `O(1)` | ~5000 s — TLE |
| Hash prefix vs suffix | `O(n)` | `O(n)` | AC if double-hashed |
| KMP `pi` + link chain | `O(n)` | `O(n)` | ~0.25 s — AC |

The hashing route works and is a fine backup, but it needs the same
discipline as file `02` §6 — a random base and a `~10¹⁸` codomain, or a
single fixed 32-bit modulus gets hacked.

---

## 7. Gotchas

- **`pi[b − 1]`, never `pi[b]`.** `pi` is indexed by *position*, the
  chain carries *lengths*. A length-`b` prefix ends at index `b − 1`.
  This one off-by-one is the whole bug surface of the problem.
- **`n = 1` must print an empty line**, not nothing and not `0`. The
  chain starts at `pi[0] = 0` and never enters the loop, so the lone
  `println()` after the loop is doing real work — do not delete it.
- **Do not sort.** The chain is already strictly decreasing; sorting
  `10⁶` ints costs more than everything else in the program combined.
- **The output is the bottleneck, not the algorithm.** `aaa…a` prints
  `999 999` numbers, roughly 6.9 MB of text. One `println` per number
  is trap 2 in `00-Java-Toolkit.md` and will TLE on its own; one
  `StringBuilder` and one flush is mandatory.
- **`0` is not a border** and neither is `n`. The loop condition
  `b > 0` handles the first; starting from `pi[n−1]` handles the
  second, because `pi` only ever records *proper* borders.
- **Do not box the printed ints.** A `print(Object)` overload calls
  `Integer.valueOf` a million times; the `print(int)` overload appends
  the digits straight into the buffer.

---

## 8. Interview angle

- **The probe is the proof, not the code.** Anyone can chain `pi`
  links; the question is "why does that enumerate *every* border?" Say
  it in one line — a shorter border of `s` is a prefix and a suffix of
  the longest border, therefore a border of it, therefore on the chain.
- **The follow-up is periods** — "now print all the ways the string can
  be built by repeating a block". That is file `04`, and it is the same
  chain read through the identity `period = n − border`.
- **The structural name to drop:** these links form the **suffix-link
  tree** of the KMP automaton. Walking from the accepting state to the
  root enumerates the borders; the same walk in Aho-Corasick enumerates
  every dictionary word ending at the current position.
- **Transfers to:** Longest Happy Prefix (LC 1392 — this problem
  truncated to its first answer), Repeated Substring Pattern (LC 459),
  Shortest Palindrome (LC 214).
