# 18. Raab Game I

> **CSES 3399** · [Task page](https://cses.fi/problemset/task/3399)
> **Difficulty** ★★★☆☆ · **Pattern** Constructive proof, then a shift
> **LeetCode cousin** Advantage Shuffle (870)
> **Harness** BufferedReader is fine

---

## 1. The problem

Two players each hold the cards `1 … n`. In each of `n` rounds both
players reveal one unused card simultaneously; whoever shows the
**higher** card scores a point, and an equal pair scores nothing for
either side. Given `n`, `a`, `b`, decide whether some pair of play
orders ends with player 1 on exactly `a` points and player 2 on
exactly `b` points — and if so, print one such pair.

**Input** — first line `t`, the number of test cases. Each of the next
`t` lines has three integers `n a b`.

**Output** — per test case, `YES` or `NO`. After `YES`, two lines: the
order of player 1's cards, then the order of player 2's cards.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n` | `1 ≤ n ≤ 100` |
| `a`, `b` | `0 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                 Output
5                     YES
4 1 2                 1 4 3 2
2 0 1                 2 1 3 4
3 0 0                 NO
2 1 1                 YES
4 4 1                 1 2 3
                      1 2 3
                      YES
                      1 2
                      2 1
                      NO
```

Case 4 4 1 is `NO` because `4 + 1 = 5` decisive rounds cannot fit in
`n = 4` rounds. Case 2 0 1 is `NO` for a subtler reason — see §2.

---

## 2. What is really being asked

**Strip the card story and this is a feasibility question with a
constructive witness.** The real work is proving exactly which
triples `(n, a, b)` are reachable; once you have the characterisation,
printing a witness is a two-line loop.

**Two necessary conditions, and they turn out to be sufficient.** The
first is obvious: there are `n` rounds and `a + b` of them are
decisive, so `a + b ≤ n`.

**The second is the whole problem: `a = 0` forces `b = 0`.** Both
players hold the same multiset, so the two hands have the same total:

```
Σ p_i = Σ q_i = n(n+1)/2   ⇒   Σ (p_i − q_i) = 0
```

**Read it as:** the round-by-round differences between player 1's card
and player 2's card must sum to exactly zero, because both players
play every card from `1` to `n` exactly once.

- `p_i` — the card player 1 shows in round `i`
- `q_i` — the card player 2 shows in round `i`
- `Σ` — sum over all `n` rounds

Now suppose `a = 0`: player 1 never wins, so `p_i − q_i ≤ 0` in every
round. A sum of non-positive numbers is zero only when every term is
zero — so every round is a tie, and therefore `b = 0` too. The same
argument with the signs flipped gives `b = 0 ⇒ a = 0`.

**That explains `2 0 1`.** It passes `a + b ≤ n` but asks player 2 to
win a round while player 1 wins none, which the sum argument forbids.

---

## 3. Brute force

**The honest first idea.** Try every pair of orderings. Player 2's
order can be fixed to `1 2 … n` without loss of generality (relabelling
rounds does not change the score), so enumerate all `n!` orders of
player 1's hand and score each one.

**Cost.** Time `O(n! · n)` per test case, space `O(n)`.

```
n = 100  ⇒  100! ≈ 9.3 × 10¹⁵⁷ permutations
Java does ~10⁸ simple ops/s  ⇒  ~10¹⁴⁹ s  ⇒  heat death, not TLE
even n = 12 already costs 12! · 12 ≈ 5.7 × 10⁹  ⇒  ~57 s
```

**Read it as:** permutation search dies before `n` reaches the teens,
and `n` goes to 100 with up to 1000 test cases, so the search space
has to be replaced by a formula, not pruned.

- `n!` — factorial, the number of orderings of `n` distinct cards

**What the brute force is still good for.** Run it for every
`(n, a, b)` with `n ≤ 7` and print which triples are reachable: the
table is exactly `a + b ≤ n` and `(a = 0) ⇔ (b = 0)`. That is how you
*find* the characterisation when the sum argument does not come to
you — and it takes two minutes.

---

## 4. Optimal approach

Once the condition holds, build the witness in two blocks: `m = a + b`
decisive rounds at the front, then `n − m` tie rounds at the back.

Player 2 simply plays `1, 2, …, n` in order. Player 1 plays the first
`m` values **rotated left by `a`**, then matches player 2 on the tail.

```
 n = 7, a = 2, b = 3   ⇒  m = 5 decisive, 2 ties

 round     1   2   3   4   5   6   7
 P1        4   5 │ 1   2   3 │ 6   7
 P2        1   2 │ 3   4   5 │ 6   7
 diff     +3  +3 │ -2  -2  -2│  0   0
 winner    P1  P1│ P2  P2  P2│ tie tie
           └ a=2 ┘└─ b=3 ──┘ └ n−m=2 ┘
```

**Read it as:** in the first `a` rounds player 1 is playing a card that
is exactly `b` higher than player 2's, so he wins; in the next `b`
rounds he is playing a card exactly `a` lower, so he loses; after that
both play identical cards and nothing is scored.

- `m` — the number of decisive rounds, `a + b`
- `diff` — `p_i − q_i`, positive when player 1 wins the round

**The construction, as steps.**

1. If `a + b > n`, print `NO`.
2. If exactly one of `a`, `b` is zero, print `NO`.
3. Otherwise print `YES`. Let `m = a + b`.
4. Player 2's whole line is `1 2 3 … n`.
5. Player 1's first `a` entries are `b+1, b+2, …, b+a` (which is
   `b+1 … m`). His next `b` entries are `1, 2, …, b`.
6. Player 1's entries from index `m` onward are `m+1, m+2, …, n`,
   identical to player 2's — the tie block.

**Why player 1's line is a permutation.** The first `m` entries are
`{b+1 … m} ∪ {1 … b} = {1 … m}`, each once; the tail is `{m+1 … n}`,
each once. Together, `{1 … n}`.

**Why the scores are right.** In round `i < a` the difference is
`(b+1+i) − (i+1) = b ≥ 1`, so player 1 wins — `a` times. In round
`a ≤ i < m` the difference is `(i−a+1) − (i+1) = −a ≤ −1`, so player 2
wins — `b` times. Note both steps need the *other* score to be
non-zero, which is exactly the condition step 2 enforced.

**Invariant.** After every round both players have played the same
number of cards from the same set `1 … n`, and the running score is
`(min(round, a), max(0, round − a))` capped at `(a, b)`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(new BufferedReader(
                new InputStreamReader(System.in)));
        StringBuilder sb = new StringBuilder();
        in.nextToken();
        int t = (int) in.nval;
        while (t-- > 0) {
            in.nextToken(); int n = (int) in.nval;
            in.nextToken(); int a = (int) in.nval;
            in.nextToken(); int b = (int) in.nval;
            // decisive rounds must fit, and one zero forces both
            if (a + b > n || (a == 0) != (b == 0)) {
                sb.append("NO\n");
                continue;
            }
            sb.append("YES\n");
            int m = a + b;
            int[] p = new int[n];
            int[] q = new int[n];
            for (int i = 0; i < m; i++) {
                p[i] = i < a ? b + 1 + i : i - a + 1;
                q[i] = i + 1;
            }
            for (int i = m; i < n; i++) {   // pure-tie tail
                p[i] = i + 1;
                q[i] = i + 1;
            }
            row(sb, p);
            row(sb, q);
        }
        System.out.print(sb);        // one write, ~2e5 numbers
        System.out.flush();
    }

    static void row(StringBuilder sb, int[] v) {
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(v[i]);
        }
        sb.append('\n');
    }
}
```

---


## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All orderings | `O(t·n!·n)` | `O(n)` | hopeless past `n=12` |
| Condition + build | `O(t·n)` | `O(n)` | 10⁵ ops total, AC |

`t · n ≤ 1000 · 100 = 10⁵`. The output is the expensive part — about
`2 · 10⁵` numbers — which is why they go into one `StringBuilder`.

---

## 7. Gotchas

- **`(a == 0) != (b == 0)` is the whole trick.** Checking only
  `a + b ≤ n` gets you a wrong answer on test `2 0 1`. Write the
  condition as a single XOR of the two zero-tests so you cannot
  accidentally check one direction only.
- **`a = b = 0` is legal and must print `YES`,** with both players
  playing `1 2 … n`. A guard like `if (a == 0 || b == 0) print NO`
  breaks this case.
- **The construction relies on `a ≥ 1` and `b ≥ 1`.** The shift amount
  is `b`; if `b` were 0 the "win" rounds would be ties. Condition 2
  makes the construction valid, not just the verdict.
- **This is a checker-judged problem.** Your two lines will not match
  the sample output byte for byte — the sample prints `1 4 3 2`, this
  solution prints `3 1 2 4`. Both are accepted. Verify locally by
  scoring your own output, never by `diff`.
- **Do not `System.out.print` per number** — that is 2·10⁵ syscalls.
  One `StringBuilder`, one flush.
- **`n = 1`.** The only legal triple is `1 0 0`; `1 1 0` and `1 0 1`
  both correctly fall out as `NO`.

---

## 8. Interview angle

- **The probe is whether you prove the impossibility or guess it.**
  Anyone can notice `a + b ≤ n`. The `Σ(p_i − q_i) = 0` argument is
  the signal — it shows you reach for an invariant instead of
  pattern-matching sample tests.
- **The expected follow-up is "now make it constructive".** Many
  candidates prove the characterisation and then flail on printing a
  witness. Practise saying the rotation out loud: *"player 2 plays in
  order; player 1 rotates the first `a+b` cards left by `a`."*
- **The harder follow-up: maximise ties given `a`.** Ties are
  `n − a − b`, so minimising `b` subject to `b ≥ 1` gives `n − a − 1`.
  They are checking which quantity the construction controls.
- **Transfers to** LeetCode 870 (Advantage Shuffle) and 455 (Assign
  Cookies): the same "sort both sides, pair the smallest winner
  against each opponent" instinct, and the same habit of proving an
  exchange argument before coding it.
