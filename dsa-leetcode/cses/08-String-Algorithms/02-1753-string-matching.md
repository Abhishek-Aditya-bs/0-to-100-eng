# 02. String Matching

> **CSES 1753** · [Task page](https://cses.fi/problemset/task/1753)
> **Difficulty** ★★★★☆ · **Pattern** KMP failure function
> **LeetCode cousin** Find the Index of the First Occurrence (LC 28)
> **Harness** FastIO required

---

## 1. The problem

Given a text string and a pattern string, count how many positions of
the text the pattern occurs at. Occurrences may overlap.

**Input.** Line 1: the text, length `n`. Line 2: the pattern, length
`m`. Both consist of characters `a … z`.

**Output.** One integer — the number of occurrences.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, text length | `1 ≤ n ≤ 10⁶` |
| `m`, pattern length | `1 ≤ m ≤ 10⁶` |
| Alphabet | `a … z` only |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
saippuakauppias
pp

Output
2
```

`saippuakauppias` (Finnish for "soap dealer", and a palindrome) holds
`pp` at index 3 and at index 10 — nowhere else.

---

## 2. What is really being asked

**This is the textbook single-pattern search, at a size where the
textbook `O(n·m)` loop is not allowed.** No costume, no twist. The
whole content is: after a partial match fails, how much of the work do
you keep?

**A mismatch is information, not a reset.**
Suppose the pattern is `ababaca` and you have matched `ababa` when the
text's next character disagrees. You already know the last five text
characters were `ababa`. So the last three were `aba` — which is a
prefix of the pattern. You may resume from "3 matched" without moving
the text cursor back at all.

**That table of fallbacks is the failure function.** `pi[i]` = the
length of the longest proper prefix of `p[0 … i]` that is also a suffix
of `p[0 … i]`. It is computed from the pattern alone, before the text
is ever touched, and it is the only precomputation the algorithm does.

**The text cursor never moves backwards.** That property is what turns
`O(n·m)` into `O(n + m)`, and it is also why KMP streams — one
character of text at a time, never a look back.

---

## 3. Brute force

**What you say out loud first:** "For each of the `n − m + 1` start
positions, compare the pattern character by character, stopping early
on a mismatch." Genuinely the right first answer — on random text it is
near-linear, because mismatches come fast.

**Cost.** Time `O(n·m)`, space `O(1)`. The adversary chooses the input:

```
text    = aaaa … a          (10⁶ a's)
pattern = aaaa … ab         (10⁶ − 1 a's, then one b)
each start position compares ~10⁶ chars before failing
total   = 10⁶ × 10⁶ = 10¹² character comparisons
Java ≈ 10⁸ ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** on an all-`a` text with a pattern that only fails at its
very last character, every start position pays the full pattern length,
so the comparisons multiply out to a trillion.

- `n − m + 1` — the number of legal start positions
- CSES ships exactly this family of tests; "usually fast" earns a TLE

---

## 4. Optimal approach

Think of the pattern as an automaton whose state `k` means "the last
`k` characters of the text matched the first `k` of the pattern".
Forward edges consume a matching character. Failure links say where to
retreat on a mismatch — without consuming anything.

```
  pattern  a  b  a  b  a  c  a        state k = k chars matched

   k :  0     1     2     3     4     5     6     7*
        ●──a──●──b──●──a──●──b──●──a──●──c──●──a──●
              │     │     │     │     │     │     │
  fail:       ▼     ▼     ▼     ▼     ▼     ▼     ▼
              0     0     1     2     3     0     1
```

**Read it as:** state 5 means `ababa` is matched; its failure link is 3
because `aba` is the longest proper prefix of `ababa` that is also a
suffix of it, so three characters survive any mismatch.

- `*` marks the accepting state, `k = m`
- `fail(k) = pi[k−1]`, one array of `m` ints — the whole structure

**The fallback in motion.** Text `abababacaba`, pattern `ababaca`:

```
  i=0..4  a b a b a      → k climbs 1,2,3,4,5
  i=5     text 'b', p[5]='c'  mismatch
          k ← fail(5) = 3 ;  p[3]='b' matches → k = 4
  i=6     'a' matches p[4]    → k = 5
  i=7     'c' matches p[5]    → k = 6
  i=8     'a' matches p[6]    → k = 7 = m   ⇒ MATCH at i−m+1 = 2
          k ← fail(7) = 1, keep scanning for overlaps
```

Note the text cursor `i` only ever moved forward, even at the mismatch.

**Building `pi` is the same loop applied to the pattern itself.** To
extend `pi[i−1]` to `pi[i]` you ask "does the border grow by one?" —
match `p[i]` against `p[j]` where `j = pi[i−1]`, falling back along
`j ← pi[j−1]` exactly as the scan does.

**The steps.**

1. Read text and pattern as `byte[]`. If `m > n`, print `0`.
2. Build `pi[0 … m−1]`: `pi[0] = 0`; for `i = 1 … m−1` set
   `j = pi[i−1]`, then `while (j > 0 && p[i] != p[j]) j = pi[j−1]`,
   then `if (p[i] == p[j]) j++`, then `pi[i] = j`.
3. Scan the text with `j = 0`: for each `t[i]`, fall back while
   `j > 0 && t[i] != p[j]`, advance `j` on a match.
4. When `j == m`, increment the counter and set `j = pi[m−1]` — **not**
   `0`, or overlapping occurrences are lost.
5. Print the counter.

**Invariant.** After processing `t[i]`, `j` is the length of the
longest prefix of `p` that is a suffix of `t[0 … i]`. Correctness of
both loops is that one sentence; the counter fires exactly when that
length reaches `m`.

**Why it is linear.** `j` increases by at most 1 per text character, so
over the whole scan it increases at most `n` times. Each iteration of
the inner `while` strictly decreases `j`, and `j` never goes below 0 —
so the inner loop runs at most `n` times in total, not per character.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] t = io.nextBytes();
        byte[] p = io.nextBytes();
        int n = t.length, m = p.length;
        if (m > n) { System.out.println(0); return; }

        int[] pi = new int[m];            // pi[i] = longest border
        for (int i = 1; i < m; i++) {
            int j = pi[i - 1];
            while (j > 0 && p[i] != p[j]) j = pi[j - 1];
            if (p[i] == p[j]) j++;
            pi[i] = j;
        }

        int j = 0;
        int count = 0;                    // <= n, fits in int
        for (int i = 0; i < n; i++) {
            while (j > 0 && t[i] != p[j]) j = pi[j - 1];
            if (t[i] == p[j]) j++;
            if (j == m) {
                count++;
                j = pi[m - 1];            // allow overlaps
            }
        }
        io.println(count);
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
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

        void println(Object o) { sb.append(o).append('\n'); }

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
| Naive shift-and-compare | `O(n·m)` | `O(1)` | ~10⁴ s — TLE |
| Rabin-Karp, one 32-bit mod | `O(n+m)` | `O(1)` | fast, **wrong** |
| Rabin-Karp, double 61-bit | `O(n+m)` | `O(1)` | ~0.35 s — AC |
| KMP failure function | `O(n+m)` | `O(m)` | ~0.15 s — AC |

**Why one 32-bit hash loses here.** Take base `B` fixed and modulus
`M ≈ 10⁹`. The scan compares `n ≈ 10⁶` window hashes against one target,
so with a *known* `B` and `M` an adversary solves for a colliding
string offline and ships it as a test — CSES does exactly this. Even
without malice, `10⁶` comparisons against a `10⁹`-sized codomain gives
a collision probability near `10⁶/10⁹ = 10⁻³` per test file. The fixes
are a **randomly chosen base at run time** and either a 61-bit prime
modulus (`2⁶¹ − 1`) or two independent 32-bit moduli multiplied out to
`~10¹⁸` of codomain. Never `long` overflow arithmetic, i.e. mod `2⁶⁴`:
the Thue-Morse anti-hash string breaks it deterministically.

---

## 7. Gotchas

- **Reset to `pi[m−1]`, not to `0`, after a match.** Text `aaaa`,
  pattern `aa`: the answer is 3, and resetting to `0` reports 2.
- **`p[j]` with `j == m` is out of bounds.** The reset must happen in
  the same iteration as the match, before the next character is read.
  Writing the check as `if (j == m)` *after* the advance does this.
- **`pi[i−1]` is read before `pi[i]` is written**, so one array in
  place is correct — but only looping `i` upward. Never reverse it.
- **`m > n` is a real test.** Guard it explicitly, so the `0` you print
  is on purpose rather than by accident.
- **Do not read `10⁶` characters into a `String`.** `charAt` is a
  bounds-checked virtual call; a `byte[]` load is one instruction.
  `Scanner` is trap 1 in `00-Java-Toolkit.md`.

---

## 8. Interview angle

- **The probe is "why is the inner `while` not quadratic?"** Use the
  potential argument: `j` rises at most `n` times over the whole scan
  and every inner iteration lowers it, so the inner loop costs `O(n)`
  in total. Reciting KMP is common; explaining its amortisation is not.
- **The follow-up is almost always many patterns at once.** One pattern
  → KMP. A set of patterns → **Aho-Corasick**: the same failure links,
  built over a trie instead of a path. See file `01` for the trie.
- **`pi[m−1]` is itself a famous answer.** It is the longest
  prefix-that-is-also-a-suffix — LC 1392, Longest Happy Prefix, is
  literally "print `pi[n−1]`". Files `03` and `04` mine the same array.
- **Transfers to:** Implement strStr (LC 28), Repeated Substring
  Pattern (LC 459), Shortest Palindrome (LC 214 — run KMP on
  `s + '#' + reverse(s)`), Longest Happy Prefix (LC 1392).

**Keep the Z-function in your fingers too.** `z[i]` is the length of
the longest common prefix of `s` and `s[i …]`. Build `z` for
`p + '#' + t` and count the indices where `z[i] == m`: same `O(n+m)`,
different mental model, and it is strictly easier to rederive at a
whiteboard than `pi`.

```java
static int[] zFunction(byte[] s) {
    int n = s.length;
    int[] z = new int[n];
    z[0] = n;
    int l = 0, r = 0;              // [l, r) = rightmost z-box
    for (int i = 1; i < n; i++) {
        if (i < r) z[i] = Math.min(r - i, z[i - l]);
        while (i + z[i] < n && s[z[i]] == s[i + z[i]]) z[i]++;
        if (i + z[i] > r) { l = i; r = i + z[i]; }
    }
    return z;
}
```

**Read it as:** reuse the answer from inside the rightmost already-known
match box, then extend it by brute force — and because `r` only ever
moves right, the total brute-force work is `O(n)`.
