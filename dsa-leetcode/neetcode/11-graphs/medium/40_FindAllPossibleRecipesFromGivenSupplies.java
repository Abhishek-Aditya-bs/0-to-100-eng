/*
Problem 40: Find All Possible Recipes from Given Supplies  [Graphs | Medium]
LeetCode: 2115 - https://leetcode.com/problems/find-all-possible-recipes-from-given-supplies/

--- PROBLEM STATEMENT ---
You have n recipes. recipes[i] is a recipe name; ingredients[i] is the list of
ingredients needed to make recipes[i] (an ingredient may itself be another
recipe). You start with an unlimited quantity of every item in supplies. A recipe
can be created if ALL of its ingredients are available (either in supplies or
already creatable). Return all recipes you can create, in any order.

Constraints:
- n == recipes.length == ingredients.length, 1 <= n <= 100
- All recipe and ingredient strings are non-empty, lowercase letters.
- All recipe names are unique; supplies are distinct from each other.

Example:
Input: recipes = ["bread","sandwich"],
       ingredients = [["yeast","flour"],["bread","meat"]],
       supplies = ["yeast","flour","meat"]
Output: ["bread","sandwich"]
(bread needs yeast+flour (both supplied); sandwich needs bread+meat, and bread is
now makeable, so both are creatable.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly sweep all recipes: on each pass, mark any recipe makeable if every
ingredient is currently a supply or an already-made recipe; keep sweeping until a
full pass makes no new recipe. Each pass is O(total ingredients) and you may need
up to n passes, giving O(n * total) time. It works but redoes a lot of checks
every pass. Space is O(supplies + recipes).

--- OPTIMAL (how I'd explain it in an interview) ---
This is a dependency-resolution / topological-sort problem. Build a directed
graph where each ingredient points to the recipes that need it, and give every
recipe an in-degree equal to the count of its ingredients that are NOT already in
supplies (supplies are satisfied from the start). Start a queue with recipes
whose in-degree is 0. Pop a recipe, mark it makeable, and for each recipe that
depends on it, decrement that recipe's in-degree; when it hits 0, enqueue it.
This is Kahn's algorithm, O(V + E) where E is total ingredient references.
*/

import java.util.*;

class FindAllPossibleRecipesFromGivenSupplies {

    public static List<String> findAllRecipes(String[] recipes,
                                              List<List<String>> ingredients,
                                              String[] supplies) {
        Set<String> supplySet = new HashSet<>(Arrays.asList(supplies));
        Set<String> recipeSet = new HashSet<>(Arrays.asList(recipes));

        // ingredient -> recipes that depend on it; and in-degree per recipe.
        Map<String, List<String>> dependents = new HashMap<>();
        Map<String, Integer> indegree = new HashMap<>();

        for (int i = 0; i < recipes.length; i++) {
            String r = recipes[i];
            int needed = 0;
            for (String ing : ingredients.get(i)) {
                if (supplySet.contains(ing)) continue; // already available, no edge
                // ing must be produced as a recipe -> edge ing -> r.
                dependents.computeIfAbsent(ing, k -> new ArrayList<>()).add(r);
                needed++;
            }
            indegree.put(r, needed);
        }

        // Kahn's BFS: start with recipes needing only supplies.
        Queue<String> q = new ArrayDeque<>();
        for (String r : recipes) {
            if (indegree.get(r) == 0) q.offer(r);
        }

        List<String> result = new ArrayList<>();
        while (!q.isEmpty()) {
            String made = q.poll();
            result.add(made);                 // this recipe is now creatable
            // It becomes available; relax recipes that depended on it.
            for (String dep : dependents.getOrDefault(made, Collections.emptyList())) {
                indegree.put(dep, indegree.get(dep) - 1);
                if (indegree.get(dep) == 0) q.offer(dep);
            }
        }
        return result;
    }

    public static void main(String[] args) {
        String[] recipes = {"bread", "sandwich"};
        List<List<String>> ingredients = Arrays.asList(
            Arrays.asList("yeast", "flour"),
            Arrays.asList("bread", "meat"));
        String[] supplies = {"yeast", "flour", "meat"};
        System.out.println(findAllRecipes(recipes, ingredients, supplies));
        // [bread, sandwich]

        String[] recipes2 = {"bread"};
        List<List<String>> ing2 = Arrays.asList(Arrays.asList("yeast", "flour"));
        String[] supplies2 = {"yeast"}; // no flour -> bread impossible
        System.out.println(findAllRecipes(recipes2, ing2, supplies2)); // []
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V + E) where E = total ingredient references.
   TIPS/GOTCHAS: An ingredient that is neither a supply nor any recipe makes its
   recipe permanently unmakeable - Kahn's naturally never frees it (in-degree stays >0).
   Only add edges for ingredients NOT already in supplies. */
