import { editorOf } from '../../../lib/modux-editor.mjs';
export * from '../../../lib/modux-editor.mjs';
export const { openEditor, save } = editorOf('20-hello-world', {
  'projects/hello-world.yaml': 'id: hello-world\nname: Hello world\npackageName: com.example.hello\noutputPath: system\n',
});
