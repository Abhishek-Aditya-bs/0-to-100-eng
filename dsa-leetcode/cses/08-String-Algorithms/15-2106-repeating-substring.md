# 15. Repeating Substring

> **CSES 2106** · [Task page](https://cses.fi/problemset/task/2106)
> **Difficulty** ★★★★☆ · **Pattern** Binary search + double hashing
> **LeetCode cousin** Longest Duplicate Substring (LC 1044) — the
> same problem, same intended solution, same collision trap
> **Harness** BufferedReader is fine

---

## 1. The problem

Find the **longest substring that occurs at least twice** in the given
string. Occurrences may overlap. If several substrings tie for longest,
any one of them is accepted; if nothing repeats, print `-1`.

**Input.** One line: a string of `n` lowercase letters.
**Output.** The substring itself, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| Alphabet | `a`–`z` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
cabababc

Output
abab
```

`abab` sits at positions 2–5 and again at 4–7 — overlapping is fine.
No length-5 substring repeats, so 4 is the maximum.

---

## 2. What is really being asked

**"Longest something that satisfies a property" is a binary search in
disguise** — provided the property is monotone. Here it is: if some
length-`L` substring occurs twice, its first `L−1` characters also
occur twice, so "a repeat of length `L` exists" is true for every `L`
up to the answer and false above it.

```
L        1   2   3   4   5   6   7
repeats? Y   Y   Y   Y   N   N   N
                     ↑ answer = 4
```

**Name it: Rabin–Karp rolling hash under a binary search.** The
decision "are two length-`L` windows equal?" compares `10⁵` windows,
which is `O(n²)` character work — unless each window is reduced to a
fixed-size fingerprint. Prefix hashes make every window `O(1)`, so one
decision costs `O(n log n)` and the whole problem `O(n log²n)`.

---

## 3. Brute force

**The honest first idea:** for each start pair `(i, j)` extend while
the characters agree and keep the best match length.

**Cost.** Time `O(n³)` naive, `O(n²)` with the DP
`match[i][j] = match[i−1][j−1] + 1`, space `O(n²)`.

```
n = 10⁵  ⇒  n² = 10¹⁰ table cells (and 40 GB at 4 bytes each)
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE and MLE together
```

**Read it as:** the quadratic DP is the LeetCode-sized answer — fine
at `n ≤ 5000`, two orders of magnitude short here. Sorting the `n`
suffixes as `String` objects is no better: `O(n² log n)` comparisons
and `O(n²)` memory.

---

## 4. Optimal approach

**The polynomial hash.** Treat the string as digits of a number in
base `b` modulo a prime `M`:

```
H[0] = 0
H[i] = H[i−1] · b + s[i]        (mod M)

hash(l … r) = H[r] − H[l−1] · b^(r−l+1)      (mod M)
```

**Read it as:** the prefix hash of `r` already contains the window's
value plus the earlier characters shifted left by the window length;
subtracting the earlier prefix, shifted by exactly that many places,
leaves the window alone.

- `b` — the base, chosen larger than the alphabet and **randomly at
  run time**
- `M` — a prime modulus near `10⁹`, so products stay under `10¹⁸`
- `H[i]` — hash of the prefix of length `i`

```
 s  =  c  a  b  a  b  a  b  c
 i     1  2  3  4  5  6  7  8
                 └──────┘  window l=4, r=7  ("abab")

 H[7] = (c a b) · b⁴  +  value("abab")
 H[3] ·  b⁴   = (c a b) · b⁴
 ────────────────────────────────────────
 H[7] − H[3]·b⁴       =  value("abab")
```

**Why two moduli, not one.** One check hashes `m ≈ 10⁵` windows and
calls any equal pair a match. By the birthday bound the chance that two
*different* windows collide is about

```
m² / (2M) = 10¹⁰ / (2 · 10⁹) ≈ 5
```

**Read it as:** with a single `10⁹`-ish modulus you do not risk a
collision, you *expect* about five of them — a wrong answer, not bad
luck. A 32-bit hash (`M ≈ 4·10⁹`, or Java `long` overflow truncated to
`int`) is worse still. Two independent moduli multiply the space:

```
M₁ · M₂ = (10⁹ + 7) · 998 244 353 ≈ 9.98 · 10¹⁷
m² / (2 M₁M₂) ≈ 5 · 10⁻⁹     per check, ~10⁻⁷ over 17 checks
```

**And why the base is random.** CSES test data is fixed and public
solutions all use the same few bases (31, 131, 1 000 003) with mod
`2⁶⁴`. Anti-hash tests — Thue–Morse strings for mod `2⁶⁴`, or
birthday-search strings for a known `(b, M)` — are constructed against
exactly those constants. Drawing `b` from `System.nanoTime()` at run
time means no fixed test can aim at your hash.

**The steps.**

1. Precompute `H₁, H₂` and the power tables — `O(n)`.
2. Binary search `L` over `1 … n−1`.
3. Per `L`: pack both window hashes into one `long` (`x·M₂ + y <
   9.2·10¹⁸`, so it fits), sort, look for equal neighbours, then
   rescan to recover the duplicate's start index — sorting destroyed
   the original order.

**Invariant.** `bLen` always holds a length for which a genuine repeat
was found and `bStart` a witness for it, so the loop can only improve
the answer, never invalidate it.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static final long M1 = 1_000_000_007L, M2 = 998_244_353L;
    static long[] p1, p2, h1, h2;
    static int n;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        String s = br.readLine().trim();
        n = s.length();

        Random rnd = new Random(System.nanoTime());
        long b1 = 256 + rnd.nextInt(1_000_000);  // random bases, so
        long b2 = 256 + rnd.nextInt(1_000_000);  // no test can aim
        p1 = new long[n + 1]; p2 = new long[n + 1];
        h1 = new long[n + 1]; h2 = new long[n + 1];
        p1[0] = p2[0] = 1;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            p1[i + 1] = p1[i] * b1 % M1;
            p2[i + 1] = p2[i] * b2 % M2;
            h1[i + 1] = (h1[i] * b1 + c) % M1;
            h2[i + 1] = (h2[i] * b2 + c) % M2;
        }

        long[] keys = new long[n];
        int lo = 1, hi = n - 1, bStart = -1, bLen = 0;
        while (lo <= hi) {                   // "repeats" is monotone
            int mid = (lo + hi) >>> 1;
            int st = find(mid, keys);
            if (st >= 0) { bStart = st; bLen = mid; lo = mid + 1; }
            else hi = mid - 1;
        }
        System.out.println(bLen == 0 ? "-1"
                : s.substring(bStart, bStart + bLen));
    }

    // start index of some length-L substring that occurs twice
    static int find(int L, long[] keys) {
        int m = n - L + 1;
        for (int i = 0; i < m; i++) keys[i] = key(i, L);
        Arrays.sort(keys, 0, m);
        long dup = -1;
        for (int i = 1; i < m; i++)
            if (keys[i] == keys[i - 1]) { dup = keys[i]; break; }
        if (dup < 0) return -1;
        for (int i = 0; i < m; i++)
            if (key(i, L) == dup) return i;
        return -1;
    }

    // both hashes of s[i .. i+L-1], packed into one long
    static long key(int i, int L) {
        long x = (h1[i + L] - h1[i] * p1[L] % M1 + M1) % M1;
        long y = (h2[i + L] - h2[i] * p2[L] % M2 + M2) % M2;
        return x * M2 + y;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| LCS-style DP | `O(n²)` | `O(n²)` | `10¹⁰` — TLE + MLE |
| Sort suffix `String`s | `O(n² log n)` | `O(n²)` | MLE |
| **Binary search + hash** | `O(n log²n)` | `O(n)` | `~0.2 s` — AC |
| Suffix array + max LCP | `O(n log n)` | `O(n)` | AC, deterministic |

The suffix-array route (file 13's machinery, taking `max lcp` instead
of `Σ lcp`) is the answer to give when the interviewer says "no
randomness allowed".

---

## 7. Gotchas

- **State the monotonicity out loud before binary searching.** If a
  length-`L` repeat exists, its length-`(L−1)` prefix repeats too —
  without that, the binary search is unjustified hand-waving.
- **A single modulus is a wrong answer, not a risk.** `m²/(2M) ≈ 5`
  expected collisions at `n = 10⁵`. Use two moduli *and* a run-time
  random base; a fixed base plus mod `2⁶⁴` has a published killer
  input (Thue–Morse).
- **Mod arithmetic sign.** The product `h1[i]*p1[L] % M1` is
  subtracted, so add `M1` before the final `%` (toolkit §6).
- **Sorting destroys the window order**, so recovering the index needs
  a second pass; reuse one `long[] keys` across all rounds.
- **Overlaps count.** On `aaaa` the answer is `aaa`, not `aa` — never
  filter occurrences by "must not overlap".
- **Print the literal `-1`**, not an empty line, when `n = 1` or every
  character is distinct.

---

## 8. Interview angle

- **The probe is the collision math.** Expect "why two hashes?" and
  answer with the birthday bound, not with "it is safer". Then offer
  the deterministic fallback (suffix array + LCP, or a suffix
  automaton taking the longest state that occurs twice).
- **Expect "what if occurrences must not overlap?"** The search
  survives: group equal hashes and require `max index − min index ≥
  L`. "At least `k` times" is the same edit — count duplicates of a
  key instead of detecting one.
- Transfers straight to LC 1044, and the binary-search-on-answer shape
  transfers to LC 1011, LC 875 and every "minimize the maximum".
