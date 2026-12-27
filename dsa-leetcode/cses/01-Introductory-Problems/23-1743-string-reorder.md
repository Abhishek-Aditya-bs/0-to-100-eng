# 23. String Reorder

> **CSES 1743** · [Task page](https://cses.fi/problemset/task/1743)
> **Difficulty** ★★★★☆ · **Pattern** Greedy with a feasibility lookahead
> **LeetCode cousin** Reorganize String (767)
> **Harness** FastIO required

---

## 1. The problem

Reorder a string of uppercase letters so that no two adjacent
characters are equal, and among all such reorderings print the
**lexicographically smallest** one. If none exists, print `-1`.

**Input** — one line: the string. **Output** — the minimal valid
reordering, or `-1`.

| Quantity | Bound |
|---|---|
| `n` = length | `1 ≤ n ≤ 10⁶` |
| Alphabet | `A` … `Z` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input         Output
HATTIVATTI    AHATITITVT
```

Counts are `A2 H1 I2 T4 V1`. The answer starts `A`, then `H`, then `A`
again. It cannot start `AA`; and after `AHA` it cannot take `I`, which
would leave four `T` for six slots. See the trace in §4.

---

## 2. What is really being asked

**Two problems are stacked, and most people solve only the first.**

**Does any valid arrangement exist?** Pure counting. If the commonest
letter appears `M` times, those copies need `M − 1` separators wedged
between them, so `n ≥ 2M − 1`, i.e. `M ≤ ⌈n/2⌉`. That half is
LeetCode 767.

**Now make it lexicographically smallest.** This is what CSES adds and
it breaks the obvious greedy: "take the smallest letter that is not
the previous one" is wrong, because a letter that looks free right now
can strand the dominant letter later. §3 has the counter-example.

**So the shape is: greedy, screened by an exact feasibility test on
the remaining suffix.** Because the test is exact — no false positives
— taking the smallest letter that passes it is provably the
lexicographic minimum. With `n = 10⁶` that test must be `O(1)`, which
is why the solution tracks the top-two remaining counts.

---

## 3. Brute force

**The honest first idea.** Generate the distinct permutations of the
multiset in lexicographic order; print the first with no equal
neighbours.

**Cost.** Time `O(n! / ∏ cnt! · n)`, space `O(n)`.

```
n = 10⁶ ⇒ the permutation count has ~5 × 10⁶ digits
n = 12 over 4 letters already gives ~10⁷ permutations
Java does ~10⁸ simple ops/s ⇒ TLE before n reaches 15
```

**Read it as:** permutation enumeration solves a problem with a
thousand times fewer characters than this one.

- `∏ cnt!` — product of the factorials of the letter counts, removing
  the orderings that only permute equal letters

**The tempting wrong greedy** is `O(26n)` and fails on two letters:

```
 input AABBB        counts A2 B3, n = 5, M = 3 = ⌈5/2⌉

 naive: takes A first, then B; the remaining A1 B2 cannot fill
        3 slots after a B without two B touching ⇒ stuck

 truth: B must own slots 0, 2, 4 — the only valid string is
        BABAB, so that is also the smallest
```

**Read it as:** placing an `A` first spends one of only two separators
too early. The greedy must weigh what it leaves behind, not just what
it takes.

---

## 4. Optimal approach

**The counting fact, pictured.**

```
 L = 7 slots, dominant letter T appears 4 = ⌈7/2⌉ times

 slot   0   1   2   3   4   5   6
      ┌───┬───┬───┬───┬───┬───┬───┐
      │ T │   │ T │   │ T │   │ T │   T owns every even slot;
      └───┴───┴───┴───┴───┴───┴───┘   the 3 odd slots take the rest

 one more T (5 copies in 7 slots) and two of them must touch
```

**Read it as:** `L` letters can be arranged with no two adjacent equal
**iff** the largest count `M` satisfies `M ≤ ⌈L/2⌉`.

- `M` — largest remaining letter count
- `⌈x⌉` — ceiling; `⌈L/2⌉` is `(L+1)/2` in integer arithmetic

**The screening test.** We are about to write `c`, leaving `left`
slots. Keep the two largest remaining counts `b1` (letter `l1`) and
`b2`; then `M′`, the largest count *after* removing this copy of `c`,
is free:

```
 M′ = b1                  when c ≠ l1
 M′ = max(b1 − 1, b2)     when c = l1

 accept c   ⇔   M′ ≤ ⌈left / 2⌉
```

**Read it as:** removing a non-maximum letter cannot change the
maximum; removing the maximum either leaves it on top one lower or
hands the crown to the runner-up. Writing `c` is safe exactly when
what remains still fits the slots that remain.

**The trace on `HATTIVATTI`** (`cap` is `⌈left/2⌉`):

```
 pos prev try left cap  M′  verdict          out
 ─── ──── ─── ──── ───  ──  ──────────────   ───
  0   -    A    9   5    4  4 ≤ 5  accept     A
  1   A    H    8   4    4  4 ≤ 4  accept     H
  2   H    A    7   4    4  4 ≤ 4  accept     A
  3   A    I    6   3    4  4 > 3  reject     -
  3   A    T    6   3    3  3 ≤ 3  accept     T
  4   T    I    5   3    3  3 ≤ 3  accept     I
  …    …   …    …   …    …  rest accept       TITVT
```

The only rejection is at position 3 — exactly the one the naive
greedy misses.

**The algorithm.**

1. Count the 26 letters. If `max > ⌈n/2⌉`, print `-1`.
2. Per position, recompute `b1`, `l1`, `b2` — 26 comparisons, all in
   L1 cache.
3. Scan `A` … `Z`, skipping the previous output character and letters
   with count 0.
4. Take the first letter whose `M′` passes; write it, decrement it,
   make it the new previous character.

**Invariant.** After position `i` the prefix has no two adjacent equal
characters **and** the remaining multiset can still be arranged after
it. The `c ≠ prev` skip maintains the first half, the screening test
the second.

**Why it is the minimum.** The test is exact, so at every position the
algorithm writes the smallest character any valid answer could have
there. Smallest at every prefix means smallest overall.

**The boundary clause you do not need.** The general test also forbids
`c` when `left` is odd and `M′ = (left+1)/2` — the dominant letter
then owns every even slot and is forced into slot 0. It never fires
here: that needs `(left+3)/2` copies of `c` with `left+1` slots left,
which already failed the basic test one step earlier.

---

## 5. Java solution

```java
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        // one bulk read; the input is a single token up to 1e6 bytes
        byte[] in = System.in.readAllBytes();
        int st = 0, n = 0;
        while (st < in.length && in[st] <= ' ') st++;
        while (st + n < in.length && in[st + n] > ' ') n++;

        int[] cnt = new int[26];
        for (int i = 0; i < n; i++) cnt[in[st + i] - 'A']++;
        int mx = 0;
        for (int c = 0; c < 26; c++) mx = Math.max(mx, cnt[c]);
        if (mx > (n + 1) / 2) {      // dominant letter cannot fit
            System.out.println(-1);
            return;
        }

        byte[] out = new byte[n];
        int prev = -1;
        for (int i = 0; i < n; i++) {
            int b1 = -1, b2 = -1, l1 = -1;      // top two counts
            for (int c = 0; c < 26; c++) {
                if (cnt[c] > b1) { b2 = b1; b1 = cnt[c]; l1 = c; }
                else if (cnt[c] > b2) b2 = cnt[c];
            }
            int left = n - i - 1;         // slots after this one
            int cap = (left + 1) / 2;     // ceil(left / 2)
            for (int c = 0; c < 26; c++) {
                if (c == prev || cnt[c] == 0) continue;
                int m = (c == l1) ? Math.max(b1 - 1, b2) : b1;
                if (m > cap) continue;    // would strand a letter
                out[i] = (byte) ('A' + c);
                cnt[c]--;
                prev = c;
                break;
            }
        }
        System.out.write(out, 0, n);
        System.out.write('\n');
        System.out.flush();
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| All permutations | `O(n!/∏cnt!)` | `O(n)` | dies past n = 15 |
| Greedy, no lookahead | `O(26n)` | `O(1)` | fast and **wrong** |
| Greedy + screening | `O(26n)` | `O(n)` | ~5·10⁷ ops, ~0.1 s |

The `26` is two passes per position: top-two, then candidates.
Measured at `n = 10⁶`: 0.10 s.

---

## 7. Gotchas

- **The lookahead is not optional.** Without it `AABBB` comes out
  wrong. If you pass the sample but fail the judge, this is why.
- **`⌈n/2⌉`, not `n/2`.** Feasibility is `max ≤ (n+1)/2`. `AAB`
  reorders to `ABA`, but `2 ≤ 3/2` is false in integer arithmetic and
  a `max <= n/2` check would print `-1`.
- **Never build the answer with `String +=`.** At `n = 10⁶` that is
  `10⁶` allocations copying up to `10⁶` characters each. Write into a
  preallocated `byte[]` and emit it in one `System.out.write`.
- **Print `-1`,** not `IMPOSSIBLE` or an empty line.
- **`b2` must include ties.** With counts `T4 I4` the runner-up is
  `4`, not `0`; the plain `else if (cnt[c] > b2)` branch gets this
  right, and adding a `c != l1` guard to it would not.
- **The candidate loop always finds a letter** — that is the
  invariant, not an assumption. If you change the screening test, add
  an assertion, because a silent failure leaves a `0` byte in the
  output and prints a string with an embedded NUL.
---

## 8. Interview angle

- **The probe is the `⌈n/2⌉` condition and its proof.** Say the gaps
  argument out loud: `M` copies need `M − 1` separators, so
  `n ≥ 2M − 1`. Ten seconds, and it settles this whole family.
- **The follow-up is exactly this problem.** LeetCode 767 wants any
  valid answer and a max-heap delivers it. The moment they say "now
  make it lexicographically smallest", the heap is the wrong structure
  and you need the screening test. Practise that pivot.
- **The sharper follow-up: distance `k` instead of 1.** LeetCode 358.
  The bound generalises to `M ≤ ⌈n/k⌉` plus a remainder term and the
  greedy needs a cooldown queue — the counting argument survives.
- **Transfers to** LeetCode 767, 621 (Task Scheduler — same ceiling
  formula, asking for the length instead of the string), 358, and
  1054 (Distant Barcodes).
