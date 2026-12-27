# 14. Distinct Subsequences

> **CSES 1149** · [Task page](https://cses.fi/problemset/task/1149)
> **Difficulty** ★★★★☆ · **Pattern** Doubling DP minus last occurrence
> **LeetCode cousin** Distinct Subsequences II (LC 940) — the same
> recurrence, same modulus, smaller `n`
> **Harness** BufferedReader is fine

---

## 1. The problem

Delete any set of characters from the string (order of the survivors
kept) and you get a subsequence. Count how many **distinct** non-empty
strings can be produced, modulo `10⁹ + 7`.

**Input.** One line: a string of `n` lowercase letters.
**Output.** One integer, the count modulo `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5·10⁵` |
| Alphabet | `a`–`z` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
aybabtu

Output
103
```

`aybabtu` has 7 characters, so `2⁷ − 1 = 127` non-empty index subsets,
but the repeated `a` and `b` collapse 24 of them onto strings that were
already produced another way, leaving 103 distinct results.

---

## 2. What is really being asked

**Subsequences are counted by strings, not by index sets.** `2ⁿ − 1`
counts *choices*; the problem counts *outcomes*. Whenever a character
repeats, two different choices spell the same string, and the entire
difficulty is deduplicating without enumerating.

**Build the answer one character at a time.** Let `dp[i]` be the number
of distinct subsequences (including the empty one) of the prefix of
length `i`. Appending character `c` gives every old subsequence, plus
every old subsequence with `c` glued on the end:

**The overlap between those two families is exactly computable.** A
string appears in both families iff it ends with `c` and was already
achievable — and the set of strings achievable *and* ending in `c` is
precisely "everything achievable before the previous `c`, plus `c`".
That is one earlier `dp` value, so the deduplication costs `O(1)`.

---

## 3. Brute force

**The honest first idea:** generate all `2ⁿ` subsequences, dump them
into a `HashSet`, print the size. It is obviously correct and it is
what you say out loud before improving it.

**Cost.** Time `O(2ⁿ · n)`, space `O(2ⁿ · n)` characters.

```
n = 30   ⇒  2³⁰ ≈ 10⁹ strings   ⇒  already hopeless
n = 5·10⁵ ⇒  2⁵⁰⁰⁰⁰⁰            ⇒  not a number, a joke
```

**Read it as:** exponential in the input length, so it dies at `n ≈ 25`
— five orders of magnitude below the constraint. The answer is asked
modulo a prime precisely because it is astronomically large, which is
itself the hint that only a counting recurrence can work.

---

## 4. Optimal approach

Write `S(p)` for the set of distinct subsequences of prefix `p`,
including the empty string. Appending `a` to `ayb`, where `a` last
occurred at position 1:

```
S(ayb)       = { "", a, y, b, ay, ab, yb, ayb }          8
S(ayb) + "a" = { a, aa, ya, ba, aya, aba, yba, ayba }    8
overlap      = { a }                                     1
             = S("") + "a"   ← S of the prefix before
                               the previous 'a'
⇒ |S(ayba)| = 8 + 8 − 1 = 15
```

**Read it as:** doubling counts every string twice if it was already
reachable while ending in `a`; those strings are exactly the ones built
before the earlier `a`, with `a` appended.

**The recurrence.**

```
dp[0] = 1                                   (empty string)
dp[i] = 2·dp[i−1] − dp[j−1]      if s[i] last occurred at j
dp[i] = 2·dp[i−1]                if s[i] is new
answer = dp[n] − 1                          (drop the empty)
```

- `dp[i]` — distinct subsequences of the first `i` characters
- `j` — the previous position holding the same character as `i`

**You never need the whole `dp` array.** The only old value ever read
is `dp[j−1]`, so keep one `long` per letter: `last[c]` = the value of
`dp` immediately before the most recent `c` was processed. Memory drops
to 26 longs.

The full trace of `aybabtu`:

```
 i  ch   dp before   2·dp    subtract        dp after
 0   –       1        –         –               1
 1   a       1        2         0               2
 2   y       2        4         0               4
 3   b       4        8         0               8
 4   a       8       16      last[a] = 1       15
 5   b      15       30      last[b] = 4       26
 6   t      26       52         0              52
 7   u      52      104         0             104
                    answer = 104 − 1 = 103
```

**Invariant.** After processing `i` characters, `dp` counts each
distinct subsequence of `s[1..i]` exactly once, and for every letter
`c`, `last[c]` holds the `dp` value from just before the last `c`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        String s = br.readLine().trim();
        int n = s.length();

        long[] last = new long[26];  // dp just BEFORE the previous c
        long dp = 1;                 // only the empty subsequence
        for (int i = 0; i < n; i++) {
            int c = s.charAt(i) - 'a';
            long cur = (2 * dp - last[c] + MOD) % MOD;
            last[c] = dp;            // remember dp before this c
            dp = cur;
        }
        System.out.println((dp - 1 + MOD) % MOD);  // drop empty
    }
}
```

One line in, one line out: this is the `00-Java-Toolkit.md` §3.1 case
where `BufferedReader` is the right tool and the byte-level harness
would be ceremony. The loop is `5·10⁵` iterations of pure arithmetic.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate + `HashSet` | `O(2ⁿ·n)` | `O(2ⁿ·n)` | dies at `n ≈ 25` |
| DP with full `dp[]` | `O(n)` | `O(n)` longs | AC, 4 MB |
| **DP with `last[26]`** | `O(n)` | `O(1)` | `~0.07 s` — AC |

---

## 7. Gotchas

- **Subtraction under a modulus needs `+ MOD`.** Java's `%` keeps the
  sign of the dividend, so `(2*dp - last[c]) % MOD` can be negative and
  the judge prints a minus sign. Toolkit §6: always `(a - b + MOD) %
  MOD`.
- **`last[c]` is `dp` *before* the previous `c`, not after.** Storing
  the post-value double-counts and the sample already breaks (you get
  102 or 104), so test on `aybabtu` before submitting.
- **Update `last[c]` before overwriting `dp`.** Swapping those two
  lines silently uses the new value and corrupts every later term.
- **`dp` must be a `long`.** With `dp` just under `MOD ≈ 10⁹`,
  `2 * dp` reaches `2·10⁹`, which is past `int` range
  (`2 147 483 647`) — an `int` accumulator goes negative on the very
  first large doubling (trap 3).
- **The answer excludes the empty string**, so subtract 1 — and do it
  modularly, since `dp` can be `0` as a residue.
- `readLine()` can carry a trailing `\r`; `.trim()` costs nothing and
  removes a class of judge-only failures.

---

## 8. Interview angle

- **The probe is "how do you deduplicate without enumerating?"** The
  answer pattern — count with doubling, then subtract the previous
  occurrence's contribution — is the same trick behind counting
  distinct palindromic subsequences and distinct paths with repeated
  labels.
- **Expect "prove the overlap formula".** Say: a string counted twice
  must end in `c` and be reachable already; the reachable-and-ending-
  in-`c` strings are in bijection with the subsequences of the prefix
  before the previous `c`. Bijection, not estimate.
- **The natural follow-up is "count distinct subsequences of length
  exactly k"** — same recurrence with a second dimension,
  `O(n·k)` — or "count distinct *substrings*", which is a completely
  different machine (CSES 2105, suffix array).
- Transfers directly to LC 940 and to LC 115 (Distinct Subsequences),
  which counts occurrences of one target rather than distinct results.
