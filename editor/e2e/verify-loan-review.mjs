// Rebuild the model through Chrome, then feed the unmodified export to the installed Maven plugin.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const editor = resolve(import.meta.dirname, '..');
const out = resolve(editor, 'e2e/.out/loan-review');
execFileSync('npm', ['run', 'e2e', '--', 'e2e/loan-review.e2e.ts'], { cwd: editor, stdio: 'inherit' });
execFileSync('mvn', [
  '-B', '-f', 'plugin', 'io.mateu.modux:modux-maven-plugin:0.8.5:generate',
  '-Dmodux.modelPath=' + resolve(out, '.modux'), '-Dmodux.outputPath=' + resolve(out, 'generated'),
], { cwd: resolve(editor, '..'), env: { ...process.env, MODUX_HOME: resolve(out, 'home') }, stdio: 'inherit' });

const read = path => JSON.parse(readFileSync(resolve(out, 'generated/procesos', path), 'utf8'));
const flow = read('workflows/LoanReview.workflow.json');
const form = read('forms/ReviewForm.form.json');
const step = name => flow.steps.find(s => s.name === name);
const review = step('Review'), approved = step('Approved'), expired = step('Expired');
assert.equal(flow.triggers[0].destination, 'loanrequested');
assert.equal(review.type, 'USER_TASK');
assert.deepEqual(review.assignment.candidateGroups, ['Custodian']);
assert.equal(review.formId, form.id);
assert.equal(form.fields[0].id, 'comment');
assert.equal(review.timeout, 'PT4H');
assert.equal(review.onTimeoutStepId, expired.id);
assert.deepEqual(approved.preconditionStepIds, [review.id]);
assert.deepEqual(expired.preconditions, [{ stepId: review.id, expression: 'false' }]);
for (const [action, path] of [[approved, '/v1/approveloan'], [expired, '/v1/expireloan']]) {
  assert.equal(action.type, 'HTTP_CALL');
  assert.equal(action.http.connection, 'lending');
  assert.equal(action.http.method, 'POST');
  assert.equal(action.http.path, path);
}
assert.equal(step('Finished').joinType, 'XOR');
assert.deepEqual(step('Finished').preconditionStepIds, [approved.id, expired.id]);
console.log('Verified the generated review, form, trigger, HTTP actions and timeout-only route.');
