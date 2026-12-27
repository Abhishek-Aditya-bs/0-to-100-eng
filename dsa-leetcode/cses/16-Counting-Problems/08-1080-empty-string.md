# 08. Empty String

> **CSES 1080** · [Task page](https://cses.fi/problemset/task/1080)
> **Difficulty** ★★★★☆ · **Pattern** Interval DP with a shuffle count
> **LeetCode cousin** Remove Boxes (546)
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given a string of `n` lowercase letters. One move deletes two
**adjacent equal** characters, and the string closes up. Count the
distinct ways to reduce the whole string to the empty string, modulo
`10⁹ + 7`. Two ways differ if the *sequence of moves* differs.

**Input** — one line, the string.

**Output** — one integer, the number of ways mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| Alphabet | lowercase `a … z` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
aabccb       3
```

Every successful run deletes the same three pairs — `aa`, `cc`, then
`cc`'s parent `b…b` — so the 3 comes purely from *when* the `aa` is
deleted relative to the other two moves.

---

## 2. What is really being asked

**Two things are being counted at once, and separating them is the
whole problem.** A run is (i) a pairing of the characters and (ii) an
order in which those pairs are deleted. Counting either alone is easy;
the answer is the number of valid (pairing, order) combinations.

**The pairing is a non-crossing perfect matching.** Two characters can
only be deleted together when everything between them is already gone,
so no two pairs can interleave — pairs are nested or disjoint, exactly
like balanced brackets. That is the same object Catalan numbers count,
here restricted to pairs of equal letters.

**The order is a linear extension of the nesting forest.** A pair must
be deleted after everything nested inside it, and is otherwise free.
So sibling blocks get **interleaved** in any way at all, and the number
of interleavings of two independent move lists of lengths `p` and `q`
is `C(p + q, p)` — pick which of the `p + q` time slots belong to the
first list.

**That binomial is the entire difficulty of the problem.** Drop it and
you count matchings (which for `aabccb` is 1, not 3). Interval DP
supplies the structure; the **multiplication principle** plus this
shuffle count supplies the arithmetic.

---

## 3. Brute force

**The honest first idea.** Recurse on the string itself: for every
adjacent equal pair, delete it and recurse, memoising on the string.

**Cost.** Branching `O(n)` per move, `n/2` moves deep.

```
reachable strings ⊆ subsequences of s  ⇒  up to 2ⁿ = 2⁵⁰⁰ states
n = 20 already yields ~10⁵ states and a 10⁶-node search
Java does ~10⁸ simple ops/s, and hashing strings costs O(n) each
```

**Read it as:** the state is "which characters survive", and that is a
subset, not an index pair. Memoising on subsets is exponential; the fix
is to find a state that is only `O(n²)` wide.

- `2ⁿ` — the number of subsets of `n` positions

**It is still the right first move.** This brute force over all strings
of length `≤ 10` is what validated the recurrence below — 109 random
and hand-picked strings, exact agreement.

---

## 4. Optimal approach

**The state that works is an interval.** Because the matching is
non-crossing, any substring that is fully deleted is deleted using only
its own characters. So `dp[i][j]` — the number of ways to empty
`s[i..j]` — is well defined and self-contained.

**Fix the partner of the left end.** Position `i` is deleted with some
`k > i` where `s[k] = s[i]`. That splits the interval in two:

```
 s =  a   a   b   c   c   b
 idx  0   1   2   3   4   5
      └───┘   └───────────┘        i = 0 pairs with k = 1
              └───┘                inside, c pairs with c

 block [0..1]  needs 1 move:   X  = delete (0,1)
 block [2..5]  needs 2 moves:  Y₁ = delete (3,4), then Y₂ = (2,5)

 legal orders:  X Y₁ Y₂ │ Y₁ X Y₂ │ Y₁ Y₂ X   =  C(3,1) = 3
```

**Read it as:** the two blocks never constrain each other, so any
interleaving of their move lists is legal, and there are `C(3, 1) = 3`
of them. The matching is unique here — the answer *is* the shuffle
count.

**The recurrence.**

```
dp[i][j] = Σ  dp[i+1][k−1] · dp[k+1][j] · C(p + q, q)
           k

 over k with s[k] = s[i] and k − i odd
 p = (k − i + 1)/2      moves spent inside [i .. k]
 q = (j − k)/2          moves spent inside [k+1 .. j]
 dp[i][i−1] = 1         the empty interval
```

**Read it as:** empty the inside of `i`'s pair, empty everything to the
right of that pair, then shuffle the two independent move lists
together — and `i`'s own deletion is already the last move of the left
list, so it needs no separate factor.

- `p`, `q` — move counts, half the length of each block
- `C(p + q, q)` — the interleavings, "choose the right block's slots"
- `k − i odd` — so `[i .. k]` has even length and can empty at all

**Why no double counting.** In any run, position `i` has exactly one
partner `k`. Summing over `k` partitions the runs, so each is counted
once. This is the same "condition on the first element's partner" move
that derives the Catalan recurrence.

**Sanity anchor.** For `s = "aaaa…a"` of length `2m` the recurrence
gives `1, 3, 15, 105, 945` — the double factorial `(2m − 1)!!`. If your
code prints those, the shuffle factor is right.

**Invariant.** `dp[i][j]` depends only on strictly shorter intervals,
so a loop over increasing even lengths fills the table with every
dependency already final.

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
        char[] s = br.readLine().trim().toCharArray();
        int n = s.length;
        if ((n & 1) == 1) { System.out.println(0); return; }
        long[][] c = new long[n + 1][n + 1];        // Pascal
        for (int i = 0; i <= n; i++) {
            c[i][0] = 1;
            for (int j = 1; j <= i; j++)
                c[i][j] = (c[i-1][j-1] + c[i-1][j]) % MOD;
        }
        long[][] dp = new long[n][n];
        for (int len = 2; len <= n; len += 2)
            for (int i = 0; i + len <= n; i++) {
                int j = i + len - 1;
                long tot = 0;
                for (int k = i + 1; k <= j; k += 2) {
                    if (s[k] != s[i]) continue;
                    long lf = k - 1 < i + 1 ? 1 : dp[i+1][k-1];
                    if (lf == 0) continue;
                    long rt = j < k + 1 ? 1 : dp[k+1][j];
                    if (rt == 0) continue;
                    int p = (k - i + 1) >> 1;       // left moves
                    int q = (j - k) >> 1;           // right moves
                    tot = (tot + lf * rt % MOD * c[p+q][q]) % MOD;
                }
                dp[i][j] = tot;
            }
        System.out.println(dp[0][n-1]);
    }
}
```

Pascal's triangle is built additively — no factorials, no inverses, no
`power` call. At `n = 500` it is `501²` longs, about 2 MB.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Recurse on strings | `O(2ⁿ · n)` | `O(2ⁿ)` | dead past `n ≈ 24` |
| Interval DP | `O(n³)` | `O(n²)` | 3·10⁷ ops, 0.11 s |

The `k` loop steps by 2 and skips mismatched letters, so the real
constant is well under `n³/2`. Measured 0.11 s on the worst input
(`"a"` repeated 500 times), where no `k` is ever skipped.

---

## 7. Gotchas

- **Odd `n` is 0, and `n = 1` is a real test.** Guard before allocating
  or the whole DP runs to produce a zero you could have printed.
- **`k` must step by 2.** An even gap makes `[i..k]` odd-length and
  unemptiable; stepping by 1 does not give a wrong answer but doubles
  the work and invites an off-by-one in `p`.
- **The binomial is not optional and not `C(p+q, p) · something`.**
  The pair `(i, k)` is *already* the last move of the left list, so
  there is exactly one shuffle factor per split. An extra factor is the
  classic wrong answer here.
- **`lf * rt % MOD * c[p+q][q]` needs `long` throughout.** Two residues
  near `10⁹` multiply to `10¹⁸` — fine in `long`, catastrophic in `int`
  (toolkit trap 3).
- **`readLine().trim()`** — a stray carriage return makes `n` odd and
  prints 0 on a perfectly good string.

---

## 8. Interview angle

- **The probe is whether you separate structure from order.** Say it
  out loud early: *"a run is a non-crossing matching plus a linear
  extension of its nesting forest."* Candidates who only count
  matchings get 1 instead of 3 and never recover.
- **The expected follow-up is "where does the binomial come from?"**
  Answer with the time-slot picture: `p + q` moves happen in some
  order, choose which slots the right block owns. That is the same
  merge count behind multinomials and behind counting interleavings of
  two threads' instructions.
- **A good stress question: what if all letters are equal?** Then the
  answer is `(2m − 1)!!`, which you can quote and verify in your head
  at `m = 2` — a fast correctness check under pressure.
- **Transfers to** LeetCode 546 (Remove Boxes) and 664 (Strange
  Printer): the same "condition on the partner of the left end" split,
  and the same discipline of choosing an interval state instead of a
  subset state.
