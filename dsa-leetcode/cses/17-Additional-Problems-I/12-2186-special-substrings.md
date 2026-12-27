# 12. Special Substrings

> **CSES 2186** · [Task page](https://cses.fi/problemset/task/2186)
> **Difficulty** ★★★★☆ · **Pattern** Prefix state equality, vector hash
> **LeetCode cousin** Contiguous Array (525) — the two-letter case
> **Harness** FastIO required

---

## 1. The problem

Given a string `s` of lowercase letters, a substring is **special** if
every character that occurs **in `s`** occurs the same number of times
in that substring. Count the special substrings.

The condition ranges over the alphabet of the **whole string**, not of
the substring: in `abccabab` the alphabet is `{a,b,c}`, so `"a"` is not
special — one `a`, no `b`.

**Input** — one line, the string `s`.

**Output** — one integer, the number of special substrings.

| Quantity | Bound |
|---|---|
| `n = ` length of `s` | `1 ≤ n ≤ 2·10⁵` |
| Alphabet | `a … z` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input          Output
abccabab       5
```

The five are `abc`, `cab`, `abccab`, `bccaba`, `ccabab`. The first two
hold one of each letter; the last three hold two of each.

---

## 2. What is really being asked

**Classification first, and the name is a trap.** "Special Substrings"
reads like [08 — String Algorithms](../08-String-Algorithms/) — suffix
automaton, Z-function, substring hashing. It is none of those. This is
a **count-the-subarrays-with-a-property** problem, the family of CSES
*Subarray Sums* and *Subarray Divisibility* in
[02 — Sorting and Searching](../02-Sorting-and-Searching/), shelved
next to [16 — Counting Problems](../16-Counting-Problems/). The
letters are just a `k`-dimensional value.

**The universal move for this family.** Define a state per prefix such
that *a substring has the property exactly when its two endpoint
states are equal*. Then the answer is `Σ C(size, 2)` over groups of
equal states, and the whole problem reduces to grouping `n+1` states.

**Finding the right state here.** Let `k` be the number of distinct
letters in `s` and pick one of them as a reference, say `ref`. A
substring `(i, j]` is special when `cⱼ[x] − cᵢ[x]` is the same value
`t` for every letter `x`, where `c` is a prefix count. Subtract the
reference equation from the rest and the unknown `t` disappears:

```
c[x] − c[ref]   must be equal at index i and at index j,
                for every letter x that occurs in s
```

**Read it as:** a prefix's state is the vector of "how far each letter
is ahead of the reference letter". Two prefixes with the same vector
bracket a special substring; nothing else matters.

---

## 3. Brute force

**The honest first idea.** Fix the left end, extend the right end,
keep `26` running counts, check whether the `k` relevant ones agree.

**Cost.** `O(n²)` with an incremental "letters at the current level"
counter, `O(n²·k)` without it.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ substrings even to look at
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the substring count alone is over budget, so no amount
of cleverness inside the loop rescues it.

**The half-clever fix, and why it still dies.** A special substring has
every letter `t` times, so its length is a multiple of `k`. Only `n/k`
lengths are possible, and for each one a sliding window of that fixed
length checks all positions in `O(n)`:

```
cost = (n / k) · n = n² / k
k = 2  ⇒  2·10¹⁰ / 2 = 10¹⁰    still ~100 s
```

**Read it as:** the fix is real, but the worst case picks `k` for you.
A string over `{a, b}` keeps the cost quadratic, so the length-multiple
observation is a dead end on its own — it survives only as the sanity
check in §7.

---

## 4. Optimal approach

Write out the prefix counts for the sample and subtract the `a` row.
`d[x]` means `c[x] − c[a]`:

```
  s     :     a   b   c   c   a   b   a   b
  index : 0   1   2   3   4   5   6   7   8
  ─────────────────────────────────────────
  c[a]  : 0   1   1   1   1   2   2   3   3
  c[b]  : 0   0   1   1   1   1   2   2   3
  c[c]  : 0   0   0   1   2   2   2   2   2
  ─────────────────────────────────────────
  d[b]  : 0  -1   0   0   0  -1   0  -1   0
  d[c]  : 0  -1  -1   0   1   0   0  -1  -1
```

Now group the indices by the pair `(d[b], d[c])`:

```
  ( 0,  0) → indices 0, 3, 6      C(3,2) = 3
  (-1, -1) → indices 1, 7         C(2,2) = 1
  ( 0, -1) → indices 2, 8         C(2,2) = 1
  ( 0,  1) → index  4             0
  (-1,  0) → index  5             0
                                  ───────────
                                  total   5
```

The first group's three pairs are `(0,3]`, `(3,6]`, `(0,6]` — that is
`abc`, `cab`, `abccab`; the other two are `(1,7] = bccaba` and
`(2,8] = ccabab`. **Exactly the five the statement lists**, recovered
without testing a single substring.

**Step 1 — the state.** Index `i` carries the `(k−1)`-vector
`d[x] = cᵢ[x] − cᵢ[ref]` over the letters occurring in `s`.

**Step 2 — make the state cheap to compare.** Comparing 25-component
vectors `2·10⁵` times is slow and awkward to key a map on, so collapse
each vector to one number with a **random linear form**:

```
H = Σ  d[x] · R[x]   (mod p),   p = 2⁶¹ − 1,  R[x] random
```

**Read it as:** each letter gets a random 61-bit weight, and the state
is the weighted sum of the differences. Equal vectors always give
equal `H`; different vectors collide with probability `1/p`.

- `Σ` (sigma) — sum over the letters that occur in `s`, excluding `ref`
- `p` — a prime, so the linear form is nonzero whenever the vector
  difference is nonzero, which is what pins the collision odds at
  `1/p ≈ 4·10⁻¹⁹`

**Step 3 — `H` updates in one operation, because it is linear.**
Appending a character `x`:

```
 x  is ref  →  every d[·] drops by 1  →  H −= Σ R[·]   (precomputed)
 x  is not  →  only d[x] rises by 1   →  H += R[x]
```

No multiplication, no rehashing — one add or one subtract per
character.

**Step 4 — count equal states.** Put the `n+1` hashes in a `long[]`,
sort, and add `C(run, 2)` per run of equal values. A hash map works
too, but `HashMap<Long,Integer>` boxes every key (traps 6 and 7) and a
primitive sort is faster.

**Invariant.** After reading `i` characters, `cur` is the hash of the
difference vector of prefix `i`; two indices share a hash exactly when
(with overwhelming probability) the substring between them is special.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long MOD = (1L << 61) - 1;   // a prime
    static long seed = System.nanoTime();

    static long rnd() {                       // splitmix64
        seed += 0x9E3779B97F4A7C15L;
        long z = seed;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        char[] s = io.next().toCharArray();
        int n = s.length;

        boolean[] seen = new boolean[26];
        for (char c : s) seen[c - 'a'] = true;
        int ref = s[0] - 'a';        // present by construction

        long[] r = new long[26];     // weights; 0 = unused
        long sum = 0;                // total of those weights
        for (int c = 0; c < 26; c++) {
            if (!seen[c] || c == ref) continue;
            r[c] = (rnd() >>> 3) % MOD;
            sum += r[c];
            if (sum >= MOD) sum -= MOD;
        }

        long[] h = new long[n + 1];  // h[i] = hash of prefix state i
        long cur = 0;
        for (int i = 0; i < n; i++) {
            int c = s[i] - 'a';
            if (c == ref) { cur -= sum; if (cur < 0) cur += MOD; }
            else { cur += r[c]; if (cur >= MOD) cur -= MOD; }
            h[i + 1] = cur;
        }
        Arrays.sort(h);

        long ans = 0;
        int i = 0;
        while (i <= n) {             // one C(run,2) per equal run
            int j = i;
            while (j <= n && h[j] == h[i]) j++;
            long c = j - i;
            ans += c * (c - 1) / 2;
            i = j;
        }
        System.out.println(ans);
    }

    // ------ input half of the harness, 00-Java-Toolkit.md §3 ------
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

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All substrings | `O(n²)` | `O(1)` | ~200 s, TLE |
| Windows of length `k·t` | `O(n²/k)` | `O(1)` | ~100 s at `k=2` |
| Hash + sort | `O(n log n)` | `O(n)` | ~0.16 s, AC |

Measured `0.16 s` on a random `2·10⁵`-character string over `{a,b}`
(the most equal states) and `0.17 s` over all 26 letters. The sort is
the only super-linear step.

---

## 7. Gotchas

- **The reference letter must actually occur in `s`.** Hard-coding
  `'a'` breaks on a string with no `a`: absent letters have
  `d[x] = −c[ref]`, so demanding equality would force `t = 0` and the
  answer would come out `0`. Taking `s[0]` is the one-character fix.
- **Absent letters must get weight `0`** and stay out of the
  precomputed `sum`, for the same reason. This is the bug that passes
  the sample (`abccabab` uses `a, b, c`) and fails the judge.
- **`k = 1` needs no special case.** With one distinct letter there are
  no weights, every hash is `0`, and the run of `n+1` equal states
  yields `n(n+1)/2` — every substring, which is correct. Check
  `"aaaa"` expects `10`.
- **The answer needs `long`.** `n = 2·10⁵` of one letter gives
  `20 000 100 000`, roughly ten times past `int` (trap 3).
- **Seed the weights at runtime.** A hard-coded seed is attackable in
  principle; `System.nanoTime()` costs nothing and makes the `4·10⁻¹⁹`
  per-pair collision bound real rather than nominal.
- **Sanity check with the length rule.** Every special substring has
  length divisible by `k`. If your answer counts something of length
  `5` when `k = 3`, the state is wrong, not the counting.

---

## 8. Interview angle

- The move being tested: "turn a property of a range into equality of
  two prefix states, then count equal pairs." Say that first; the
  `k`-dimensional part is a detail after it.
- **Expected follow-up:** "find the *longest* special substring." Same
  states, but store the first index seen per state and track
  `i − first`, instead of counting pairs.
- **Second follow-up:** "without randomness?" Yes — radix-sort the
  `n+1` vectors on their `k−1` components: `O(n·k)`, exact, at the
  cost of `25·(n+1)` scratch integers and much more code.
- **Transfers to:** LeetCode 525 (Contiguous Array) is precisely the
  `k = 2` case, 1371 (Longest Substring with Even Vowel Counts) is the
  same idea with a 5-bit parity state, and 560 (Subarray Sum Equals K)
  is the scalar ancestor of all of them.
