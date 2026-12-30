---
title: Working Together
description: Several people, or a person and several agents, on the same model — branches, pull requests, and what to do when Git stops
---

The model is files in your repository, so you work on it as you work on code: each one in the IDE, on a branch, and
together through a pull request. There is no modux server to log in to, and no editing of one diagram by two people at once.

## A change, from start to end

1. Make a branch and change the model, in the editor or by hand.
2. `mvn modux:validate`, and `mvn modux:generate` if the generated code is in the repository.
3. Open the pull request. The model has one file per element, so the diff says which elements change.
   [`modux:changes`](/reference/maven-plugin/#goal-changes) says who the change breaks, with a drawing.
4. Somebody reviews and merges it.

## When Git stops with a conflict

Git merges lines and knows nothing of the model. Two people who each add a *different* aggregate to a context write in the
same place of the same list, and Git calls it a conflict. Bring the main branch to yours, and finish it with:

```bash
git merge origin/main        # or git rebase, or git cherry-pick
mvn modux:merge
git commit                   # after a rebase: git rebase --continue
```

*Since 0.8.8.* It takes the files of the model and the views that are in conflict and merges them by what they say: elements,
fields and boxes are known by their id, not by their line. It stages the result and never commits.

What both sides changed is yours to decide, and it says what it is:

```text
Modux: modux/models/loan.yaml: Loan › fields › due › type: mine «date», theirs «string»
```

Resolve that file by hand, or run it again with `-Dmodux.keep=mine` or `-Dmodux.keep=theirs`. That is only for what both
changed: the rest is kept from both sides. «Mine» is your work in a rebase too, where Git calls it the other way round.

| Each side… | |
|---|---|
| adds something different to the same list | Both stay |
| changes different fields of the same element | Both stay |
| changes the same field to different values | You decide |
| removes something / changes that same thing | You decide |
| puts a list in a different order, or adds a step in the same place of an operation | You decide |
| changes a list whose items have no id, such as environment variables | You decide |

- **Run `mvn modux:validate` after any merge, also when Git found no conflict.** One side removes an aggregate, the other adds
  a use case that uses it: there is no line in common, and the model is broken. `modux:merge` checks the references at
  the end, but you only run it when Git stops.
- A pull request that shows conflicts on the web of your Git host is resolved on your machine, as above, and pushed.
- Comments written by hand in a file are lost when it is merged. It tells you which files had them.

## While you draw

If the model changes on disk with your edits unsaved, by a `git pull` or by an agent, the editor merges both in the same
way. See [When the model changes while you draw](/manual/graphical-editor/#when-the-model-changes-while-you-draw).

## Who may change what

Your repository decides, with protected branches and required reviews. The editor has no permissions of its own: the model is
a file, and who can open it can change it. What the people who *use* the generated system may do is another matter: see
[Permissions of Your Own](/manual/own-permissions/).
