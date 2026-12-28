# Model a four-hour tool loan review

In the IntelliJ plugin, create a Modux project called **Tools** and open an empty view. Use the Build palette to drop elements. Select a box or a catalog row to edit it on **Main**. The steps below use the English labels.

1. Draw a **Context** called Loans. Enlarge it and place three **Use case** boxes inside, named RequestLoan, ApproveLoan and ExpireLoan. Check **Exposed** on each. Add the **Event** LoanRequested inside Loans.
2. Add a **Service (deployment)** named Lending. With only one context, its module is assigned automatically. Draw an **Actor** named Custodian.
3. Draw a **Model** called ReviewDetails and drop a **Field** named comment on it. Create a **Page** called ReviewForm. Choose FORM as the page type and ReviewDetails as its view model.
4. Draw a **Workflow** called LoanReview. Enlarge it and drop three **Step** boxes inside, named Review, Approved and Expired.
5. Use **Magic connector** from RequestLoan to LoanRequested, then from LoanRequested to LoanReview. Connect Review to Approved. Leave Expired unconnected.
6. On Approved choose **Run use case** → ApproveLoan. On Expired choose ExpireLoan.
7. On Review choose **Assigned role** → Custodian and **Task form** → ReviewForm. Set **Deadline** to `PT4H`, press Enter, then choose **On timeout** → Expired. A separate timeout line appears. To change it to an ordinary route, remove the timeout line first.
8. Save and reopen. Check that the task still points to Expired. Generate with the EventConductor timeout support from [#253](https://github.com/miguelperezcolom/modux/pull/253).

Submitting the form means approval. The comment is optional. This example has no rejection decision. Expiry is triggered only by the four-hour timeout. The example uses new steps whose types Modux infers. When reusing a model with explicit step types, check that Review is USER_TASK in **All fields**.

## Repeat the proof from the repository root

Use Node 24, Chrome, JDK 21, Maven and the locally installed Modux Maven plugin 0.8.5 with the generator from #253. Install editor dependencies with `npm ci --prefix editor`. Run the following command.

```sh
node editor/e2e/verify-loan-review.mjs
```

The Chrome test uses the same Archi web component as the plugin, initialized with only the project metadata. It builds the model through the UI, saves and reloads it. The script runs Maven on that export and checks the event trigger, candidate group, generated form, HTTP paths, deadline, timeout guard and exclusive join.

Inspect the result under `editor/e2e/.out/loan-review/`. Each run replaces this test directory.

- `screen.png` shows the reloaded diagram.
- `.modux/` contains the saved model.
- `generated/procesos/workflows/LoanReview.workflow.json` contains the engine definition.
- `generated/procesos/forms/ReviewForm.form.json` contains the form definition.

This verifies generation. The harness does not launch IntelliJ or an EventConductor server. Running the process also requires a configured Lending connection, event delivery, the Custodian group and implementations of the loan actions.
