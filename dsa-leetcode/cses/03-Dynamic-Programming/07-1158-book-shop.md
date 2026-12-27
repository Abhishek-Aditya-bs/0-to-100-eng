# 07. Book Shop

> **CSES 1158** · [Task page](https://cses.fi/problemset/task/1158)
> **Difficulty** ★★★☆☆ · **Pattern** 0/1 knapsack, maximise
> **LeetCode cousin** Partition Equal Subset Sum (LC 416) — the
> boolean form of this exact knapsack
> **Harness** BufferedReader is fine

---

## 1. The problem

A shop sells `n` books. Book `i` costs `hᵢ` and has `sᵢ` pages. You
have `x` to spend and each book may be bought at most once. Maximise
the total number of pages you can buy.

**Input.** Line 1: `n` and `x`. Line 2: the prices `h₁ … hₙ`.
Line 3: the page counts `s₁ … sₙ`.

**Output.** One integer: the maximum number of pages.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (books) | `1 ≤ n ≤ 1000` |
| `x` (budget) | `1 ≤ x ≤ 10⁵` |
| `hᵢ`, `sᵢ` | `1 ≤ hᵢ, sᵢ ≤ 1000` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
4 10
4 8 5 3
5 12 8 1

Output
13
```

Books 1 and 3 cost `4 + 5 = 9` and give `5 + 8 = 13` pages. Book 2
alone gives 12 pages for 8, and adding book 4 to it costs 11 — over
budget. 13 is the best reachable total.

---

## 2. What is really being asked

**This is 0/1 knapsack, the maximise variant, in plain clothes.**
Prices are weights, pages are values, the budget is the capacity. The
statement barely bothers to disguise it — "each book may be bought
only once" is the sentence that names the variant.

**"At most once" is the entire difficulty.** In problems 02–04 a coin
was reusable, so `dp[s]` could read `dp[s - c]` from the freshly
updated table and pick up extra copies for free. Here that reuse is a
bug: it would buy the same book twice. The fix is one character —
sweep the budget **downwards** — and the reason is worth stating
precisely rather than memorising.

**Why does the direction fix it?** Think of the honest 2D table,
`dp[i][j]` = best pages using books `1..i` with budget `j`. The
0/1 recurrence reads the **previous** row:

```
dp[i][j] = max( dp[i-1][j],              skip book i
                dp[i-1][j-h_i] + s_i )   buy book i
```

**Read it as:** either book `i` is left on the shelf, in which case
nothing changes, or it is bought, in which case you pay `hᵢ` and add
`sᵢ` to the best you could do with the *earlier* books only.

- the key term is `dp[i-1][…]`, not `dp[i][…]`: book `i` may not
  appear in the sub-solution it builds on
- collapsing to one array, `dp[j]` must still hold row `i-1` when you
  read `dp[j - hᵢ]` — and a descending `j` guarantees exactly that,
  because cells to the *left* are untouched so far this pass

---

## 3. Brute force

**The honest first idea.** Try every subset of books, keep the ones
whose total price is `≤ x`, take the best page total. It is the
definition of the problem, written as code.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 20   ⇒ 2²⁰ ≈ 10⁶ subsets          instant
n = 30   ⇒ 2³⁰ ≈ 1.1 × 10⁹ subsets    ~30 s
n = 40   ⇒ 2⁴⁰ ≈ 1.1 × 10¹²           ~3 hours
n = 1000 ⇒ 2¹⁰⁰⁰ ≈ 10³⁰¹
Java ≈ 10⁸ simple ops/s ⇒ TLE from n ≈ 28
```

**Read it as:** each book independently doubles the search space, so
subset enumeration is usable only up to about 25 items. The real bound
is 1000, which is forty times past the wall.

**The structure it wastes.** Two subsets of the first `i` books that
cost the same are interchangeable from then on — only the money left
matters, and there are at most `x + 1 = 10⁵` such values. So `2ⁿ`
subsets collapse into `n · x` states.

**Meet in the middle is the wrong fix here.** Halving gets
`O(2^(n/2))`, which wins when `n ≤ 40` and the budget is huge — but
here `n` is 1000 and `x` only `10⁵`. Knowing *which* bound is small is
how you choose.

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[j] = max pages buyable with budget exactly
                   j or less, using the books seen so far
transition on book (h, s), for j DESCENDING from x to h:
             dp[j] = max( dp[j], dp[j - h] + s )
base       dp[j] = 0 for all j   (buy nothing, read nothing)
answer     dp[x]
order      books OUTER, budget DESCENDING INNER
```

**Read it as:** offer each book once; for every budget level, compare
"do not buy it" against "buy it and add its pages to the best plan
that had `h` more money left".

- descending `j` ⇒ each book is used at most once (0/1)
- ascending `j` ⇒ each book becomes reusable (unbounded) — that is
  problem 04's sweep, and here it would be a wrong answer

**The table for the sample** (one row per book offered):

```
   budget j │ 0  1  2  3  4  5  6  7  8  9 10
 ───────────┼─────────────────────────────────
 start      │ 0  0  0  0  0  0  0  0  0  0  0
 + b1 (4,5) │ 0  0  0  0  5  5  5  5  5  5  5
 + b2 (8,12)│ 0  0  0  0  5  5  5  5 12 12 12
 + b3 (5,8) │ 0  0  0  0  5  8  8  8 12 13 13
 + b4 (3,1) │ 0  0  0  1  5  8  8  8 12 13 13
                                            ▲
                                       answer 13
```

**Read it as:** after book 2 the best plan at budget 10 is "book 2
alone", 12 pages. Book 3 then finds `dp[10-5] + 8 = 5 + 8 = 13`,
which is books 1 and 3 — and it beats 12. Book 4 improves nothing at
budget 10; its only mark on the table is `dp[3] = 1`.

**Watch the descending sweep work.** Offering book 3, `dp[9]` reads
`dp[4] = 5` — the value from *before* book 3, so it cannot be double
counted. Sweeping upward, `dp[10]` would later read a `dp[5] = 8` that
already contains book 3 and report `16` pages from one copy.

**The steps.** Read `n`, `x`, prices and pages; allocate a zeroed
`int[x+1]`; for each book `(h, s)` sweep `j` from `x` down to `h`
relaxing `dp[j] = max(dp[j], dp[j-h] + s)`; print `dp[x]`.

**Invariant.** After the pass for book `i`, `dp[j]` is the best page
total achievable with budget `j` using a subset of books `1..i`, each
taken at most once.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int x = Integer.parseInt(st.nextToken());

        int[] price = new int[n];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            price[i] = Integer.parseInt(st.nextToken());
        }

        int[] pages = new int[n];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            pages[i] = Integer.parseInt(st.nextToken());
        }

        int[] dp = new int[x + 1];

        for (int i = 0; i < n; i++) {
            int h = price[i], s = pages[i];
            // DESCENDING: each book offered at most once
            for (int j = x; j >= h; j--) {
                int cand = dp[j - h] + s;
                if (cand > dp[j]) dp[j] = cand;
            }
        }

        System.out.println(dp[x]);   // dp is non-decreasing
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Subset enumeration | `O(2ⁿ·n)` | `O(n)` | **TLE** past `n ≈ 28` |
| Meet in the middle | `O(2^(n/2))` | `O(2^(n/2))` | **TLE**: `n` is 1000 |
| 2-D knapsack | `O(n·x)` | `O(n·x)` | **MLE**: `10⁸` ints = 400 MB |
| 1-D backward sweep | `O(n·x)` | `O(x)` | **Accepted**, 400 kB |

---

## 7. Gotchas

- **Sweep `j` downwards.** Ascending turns every book into an
  unlimited supply. On the sample it prints `16` (book 3 bought
  twice, `8 + 8`) instead of `13` — a wrong answer that still looks
  plausible, which is the worst kind.
- **Stop the inner loop at `j = h`.** Below the price the book is
  unaffordable and `dp[j - h]` is out of bounds.
- **`int` is enough; `long` is not.** The ceiling is
  `n · max(sᵢ) = 10⁶`, nowhere near `2.1·10⁹`. A `long[]` doubles
  memory traffic on a `10⁸` loop — the rare case where trap 3 argues
  the other way. Boxed `Integer[]` is trap 6 and a guaranteed TLE.
- **No 2-D array.** `1000 × 100001` ints is 400 MB against a 512 MB
  limit. The recurrence reads only row `i-1`, so one row suffices.
- **The answer is `dp[x]`, and you need not spend it all.** `dp` is
  non-decreasing, so the last cell already covers "spend less". No
  `max` scan, no exact-spend requirement.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you derive the descending
  sweep from the 2-D recurrence instead of reciting it. "The 0/1
  transition reads row `i-1`, and descending `j` keeps the left-hand
  cells on row `i-1`" is the answer that proves you compressed it.
- **The follow-up they ask next.** "Which books did you buy?" Keep
  the 2-D table and walk back from `(n, x)`, comparing `dp[i][j]`
  with `dp[i-1][j]`. The `O(n·x)` memory you just saved has to come
  back — name that trade-off out loud.
- **The bounds follow-up.** "`n ≤ 40`, `x ≤ 10¹⁸`." The
  budget-indexed table dies and meet-in-the-middle wins: `2²⁰`
  subsets per half, sort one, binary-search the other.
- **Where the pattern transfers.** Partition Equal Subset Sum (LC
  416) is this with booleans, Target Sum (LC 494) with counts, Ones
  and Zeroes (LC 474) with two capacities. One skeleton, four
  aggregations.
