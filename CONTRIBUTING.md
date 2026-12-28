# Contributing to Pixiee

Every task gets its own branch and pull request. Nobody commits directly to `main`, including the maintainer.

1. **Start from the latest `main`.** If you don't have write access, fork the repo first and update your fork.
   ```bash
   git checkout main
   git pull
   git checkout -b short-task-name
   ```
2. **Work only on that branch.** Keep it to one task, and commit as you go. Don't remove or change an existing feature unless the maintainer has agreed. Before opening a pull request, check that existing features still work:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
   If a test fails, fix the code rather than the test. Add a test for any new feature you want protected.
3. **Open a pull request when the work is complete.**
   ```bash
   git push -u origin short-task-name
   gh pr create
   ```
4. **Merge when it's ready.** The `build` check must pass and all review comments must be resolved. The maintainer then uses **Squash and merge**.
5. **Delete the branch after merging.** GitHub removes branches in this repo automatically. If you used a fork, click **Delete branch** on the pull request. Then clean up your computer:
   ```bash
   git checkout main
   git pull --prune
   git branch -D short-task-name
   ```

Start the next task from step 1 with a new branch.
