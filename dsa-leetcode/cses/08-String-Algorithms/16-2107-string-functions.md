# 16. String Functions

> **CSES 2107** · [Task page](https://cses.fi/problemset/task/2107)
> **Difficulty** ★★★★☆ · **Pattern** Z-function and KMP failure links
> **LeetCode cousin** Implement strStr (LC 28) and Shortest
> Palindrome (LC 214) — both are one call to the functions built here
> **Harness** FastIO required

---

## 1. The problem

Print two arrays for one string: the **z-array** and the **prefix
function**. CSES defines them 1-indexed as

- `z(i)` = the longest substring starting at `i` that is also a prefix
  of the whole string, with `z(1) = 0` by convention;
- `π(i)` = the longest substring ending at `i` that is a prefix of the
  string and has length at most `i − 1` (a *proper* border).

**Input.** One line: a string of `n` lowercase letters.
**Output.** Two lines: the `n` values of `z`, then the `n` of `π`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a`–`z` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
abaabca

Output
0 0 1 2 0 0 1
0 0 1 1 2 0 1
```

`z(4) = 2` because `abca` starts with `ab`, matching the prefix `ab`.
`π(5) = 2` because `abaab` ends with `ab`, which is a prefix and is
shorter than the whole prefix.

---

## 2. What is really being asked

**Both functions answer "how much of the prefix shows up here?", from
opposite ends.** `z` looks forward from position `i`; `π` looks
backward at the prefix ending at `i`. Every classic string algorithm —
matching, periods, borders, palindromic prefixes — is one of these two
arrays plus a one-line reading.

**Name it: Z-algorithm and the KMP failure function.** Both are
quadratic when written naively and both have a linear trick, but
different ones: `z` reuses a *window* of already-matched text, `π`
reuses a *chain* of shorter borders. The only other risk here is the
I/O — `2·10⁶` integers, about 14 MB of digits, on a 1-second limit.

---

## 3. Brute force

**The honest first idea:** for each `i` walk forward comparing
`s[i+k]` with `s[k]` until they differ (that is `z`), and for `π` try
every border length from `i−1` downwards.

**Cost.** Time `O(n²)` for `z`, `O(n³)` for the naive `π`, space
`O(n)`.

```
n = 10⁶  ⇒  n² = 10¹² comparisons (string aaaa…a is the killer)
Java does ~10⁸ simple ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** on `aaaa…a` every naive scan runs to the end of the
string, so the quadratic case is the *typical* case here, not a corner
case.

---

## 4. Optimal approach

### 4.1 The z-array: keep the rightmost match window

Maintain `[l, r)`, the match window whose *right end is furthest right*
among all windows found so far, with the guarantee
`s[l … r−1] = s[0 … r−l−1]`. For `i` inside the window, the text at `i`
is a copy of the text at `i − l`, so `z[i]` starts for free at
`min(r − i, z[i − l])` and only the part beyond `r` is ever compared.

```
 s  =  a  a  b  a  a  b            n = 6
 i     0  1  2  3  4  5
 z     0  1  0  3  1  0     (z[0] = 0 by the CSES rule)

 after i = 3 the window is [l, r) = [3, 6), and
 s[3..5] = "aab" = s[0..2], the prefix

 i = 4 :  mirror position i − l = 1,  z[1] = 1
          cap by r − i = 2   ⇒  start at 1, extend, fail
          ⇒ z[4] = 1 with ONE comparison, not four
```

**Read it as:** everything inside the window is already known by
symmetry; only characters to the right of `r` are ever examined, and
`r` never moves left — so the total comparison count is `O(n)`.

### 4.2 The prefix function: follow the failure links

`π(i)` is the longest proper border of the prefix of length `i`. Draw
node `i` as a child of node `π(i)` and the borders form a **tree**:

```
 s = a b a a b c a         π = 0 0 1 1 2 0 1

  0  ""
  ├── 1  "a"
  │   ├── 3  "aba"
  │   ├── 4  "abaa"
  │   └── 7  "abaabca"
  ├── 2  "ab"
  │   └── 5  "abaab"
  └── 6  "abaabc"
```

**The path from a node to the root lists every border of that prefix.**
Node 5 (`abaab`) climbs 5 → 2 → 0, so its borders are `ab` and the
empty string — and nothing else.

That tree *is* the algorithm. To extend prefix `i−1` by `s[i]`, start
at `j = π(i−1)` and walk up the links while `s[i] ≠ s[j]`; the first
`j` whose next character matches gives `π(i) = j + 1`.

**The steps.**

1. `z[0] = 0` per the statement, then sweep `i = 1 … n−1` with the
   `[l, r)` window, updating it whenever `i + z[i] > r`.
2. `π[0] = 0`, then sweep `i = 1 … n−1`, falling back through
   `j = pi[j−1]` until a match or `j = 0`. Write both as raw bytes.

**Why the fallback loop is linear.** `j` grows by at most 1 per
position, so it grows at most `n` times overall — and therefore falls
at most `n` times. Amortized `O(1)` per character.

**Invariant.** At the top of iteration `i`, `r` is the largest right
end of any prefix-match found so far (for `z`), and `j` is the length
of the longest border of `s[0 … i−1]` still extendable (for `π`).

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = new byte[1000006];
        int n = io.nextToken(s);

        int[] z = new int[n];            // z[0] stays 0 by the rules
        for (int i = 1, l = 0, r = 0; i < n; i++) {
            if (i < r) z[i] = Math.min(r - i, z[i - l]);
            while (i + z[i] < n && s[z[i]] == s[i + z[i]]) z[i]++;
            if (i + z[i] > r) { l = i; r = i + z[i]; }
        }
        for (int i = 0; i < n; i++) wr(z[i], i + 1 < n ? ' ' : '\n');

        int[] pi = new int[n];
        for (int i = 1; i < n; i++) {
            int j = pi[i - 1];
            while (j > 0 && s[i] != s[j]) j = pi[j - 1];  // fall back
            if (s[i] == s[j]) j++;
            pi[i] = j;
        }
        for (int i = 0; i < n; i++) wr(pi[i], i + 1 < n ? ' ' : '\n');
        fw();
        System.out.flush();
    }

    // ---- byte-level writer: 14 MB of digits, no String built ----
    static byte[] ob = new byte[1 << 16];
    static int op = 0;

    static void wr(int x, int sep) throws IOException {
        if (op + 13 > ob.length) fw();
        if (x == 0) ob[op++] = '0';
        else {
            int st = op;
            while (x > 0) {
                ob[op++] = (byte) ('0' + x % 10);
                x /= 10;
            }
            for (int a = st, b = op - 1; a < b; a++, b--) {
                byte t = ob[a]; ob[a] = ob[b]; ob[b] = t;
            }
        }
        ob[op++] = (byte) sep;
    }

    static void fw() throws IOException {
        System.out.write(ob, 0, op);
        op = 0;
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        FastIO() { in = new DataInputStream(System.in); }
        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }
        int nextToken(byte[] dst) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int m = 0;
            while (c > ' ') { dst[m++] = (byte) c; c = read(); }
            return m;
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Naive `z`, naive `π` | `O(n²)`–`O(n³)` | `O(n)` | `10¹²` — TLE |
| Hashing + binary search | `O(n log n)` | `O(n)` | passes, pointless |
| **Z-algorithm + KMP** | `O(n)` | `O(n)` ints | `~0.12 s` — AC |

Measured at `n = 10⁶`: 0.12 s wall, 13.8 MB of output. The same code
with `StringBuilder` output roughly triples the memory traffic —
`char` is 2 bytes and `toString()` copies the whole buffer again.

---

## 7. Gotchas

- **CSES sets `z(1) = 0`, textbooks set `z[0] = n`.** Printing `n` in
  the first slot fails every test while your algorithm is correct.
- **`π` must be a *proper* border** (`length ≤ i − 1`), so a prefix is
  never its own border; that is why the scan starts at `pi[i-1]` and
  not at `i`.
- **Fall back with `pi[j - 1]`, never `pi[j]`.** The off-by-one is
  silent: it still terminates, and it still produces plausible numbers.
- **`2·10⁶` integers is ~14 MB.** A `StringBuilder` holds them as
  `char` (28 MB) and `toString()` copies again — write digits into a
  `byte[]` and flush in 64 kB blocks instead (toolkit trap 2, one
  level deeper).
- **Read the string as bytes.** `Scanner` on a `10⁶` line is an
  instant TLE, and both arrays stay `int[]` (4 MB each) — an
  `ArrayList<Integer>` is 16× bigger and boxed.

---

## 8. Interview angle

- **The probe is "what do you do with these arrays?"** Matching is
  `z` on `p + '#' + s`, looking for `z(i) = |p|`; the **smallest
  period** is `n − π(n)`, and the string is that period repeated
  exactly when `n mod (n − π(n)) = 0`.
- **Expect "list every border of the string"** — walk the failure
  chain `n → π(n) → π(π(n)) → … → 0`, which is CSES 1733 Finding
  Borders and comes straight off the tree drawn above.
- **Expect the amortization proof.** For `z`: `r` never decreases and
  each comparison either fails once per position or pushes `r` right.
  For `π`: `j` rises at most `n` times, so it falls at most `n` times.
- Transfers to LC 28 (strStr), LC 214 (Shortest Palindrome — run `π`
  on `s + '#' + reverse(s)`) and LC 459 (Repeated Substring Pattern —
  the period test above).
