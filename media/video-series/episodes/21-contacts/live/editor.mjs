import { editorOf } from '../../../lib/modux-editor.mjs';
export * from '../../../lib/modux-editor.mjs';
export const { openEditor, save } = editorOf('21-contacts', {
  'projects/contact-book.yaml': 'id: contact-book\nname: Contact book\npackageName: com.example.contacts\noutputPath: system\n',
});
