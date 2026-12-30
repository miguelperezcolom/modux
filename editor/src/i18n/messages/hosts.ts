/** Messages of the hosts area. Keys are prefixed with 'hosts.'; `es` must have exactly the keys of `en`. */
export const en = {
  'hosts.loadingModel': 'Loading the model…',

  // modux-editor-connected (web app, REST)
  'hosts.connected.reloadedExternally': 'The model changed outside this editor: reloaded (undo history reset)',
  'hosts.connected.commandRejected': 'The server rejected the command ({status})',

  // modux-editor-ide / modux-archi-ide (IDE plugin)
  'hosts.ide.noBridge': 'No bridge to the IDE: this component only works inside the plugin.',
  'hosts.ide.noBridgeShort': 'No bridge to the IDE',
  'hosts.ide.openViewFailed': 'Could not open the view: {message}',
  'hosts.ide.saveFailed': 'Could not save: {message}',
  'hosts.ide.imageFailed': 'Saved, but not the image of the view: {message}',
  'hosts.ide.pageFailed': 'Could not export the page: {message}',
  'hosts.ide.applyFailed': 'Could not apply: {message}',
  'hosts.ide.undoConflict': 'Cannot undo: {element} was changed from somewhere else since. Undo starts again from here.',
  'hosts.ide.clash': 'You and the disk changed the same thing. Nothing is saved until you choose; everything else is kept from both.',
  'hosts.ide.clashSides': 'yours «{mine}», on disk «{theirs}»',
  'hosts.ide.clashRemoved': 'removed',
  'hosts.ide.clashChanged': 'changed',
  'hosts.ide.clashOrder': 'the order',
  'hosts.ide.keepMine': 'Keep mine',
  'hosts.ide.keepTheirs': 'Keep what is on disk',
  'hosts.ide.thisView': 'This view',
  'hosts.ide.reloadFailed': 'The model changed on disk and could not be read: {message}',
  'hosts.ide.retry': 'Try again',
  'hosts.ide.unprojectedTypes': 'This model has elements the editor does not draw yet: {types}. They are kept intact on disk.',
  'hosts.ide.referencedModelNotFound': 'Cannot find the model of {project}. Clone it next to this repository, or give the reference a path.',
  'hosts.ideFs.readOnlyReference': "Another project's model is read-only",

  // default names written into the model (in the UI language)
  'hosts.default.project': 'project',
} satisfies Record<`hosts.${string}`, string>;

export const es: Record<keyof typeof en, string> = {
  'hosts.loadingModel': 'Cargando el modelo…',

  'hosts.connected.reloadedExternally': 'El modelo ha cambiado fuera de este editor: recargado (historial de deshacer reiniciado)',
  'hosts.connected.commandRejected': 'El servidor rechazó el comando ({status})',

  'hosts.ide.noBridge': 'Sin puente con el IDE: este componente solo funciona dentro del plugin.',
  'hosts.ide.noBridgeShort': 'Sin puente con el IDE',
  'hosts.ide.openViewFailed': 'No se pudo abrir la vista: {message}',
  'hosts.ide.saveFailed': 'No se pudo guardar: {message}',
  'hosts.ide.imageFailed': 'Guardado, pero no la imagen de la vista: {message}',
  'hosts.ide.pageFailed': 'No se pudo exportar la página: {message}',
  'hosts.ide.applyFailed': 'No se pudo aplicar: {message}',
  'hosts.ide.undoConflict': 'No se puede deshacer: {element} ha cambiado desde otro sitio. El historial empieza de nuevo aquí.',
  'hosts.ide.clash': 'Tú y el disco habéis cambiado lo mismo. No se guarda nada hasta que elijas; de lo demás se conserva todo.',
  'hosts.ide.clashSides': 'lo tuyo «{mine}», en el disco «{theirs}»',
  'hosts.ide.clashRemoved': 'borrado',
  'hosts.ide.clashChanged': 'cambiado',
  'hosts.ide.clashOrder': 'el orden',
  'hosts.ide.keepMine': 'Conservar lo mío',
  'hosts.ide.keepTheirs': 'Conservar lo del disco',
  'hosts.ide.thisView': 'Esta vista',
  'hosts.ide.reloadFailed': 'El modelo ha cambiado en el disco y no se ha podido leer: {message}',
  'hosts.ide.retry': 'Reintentar',
  'hosts.ide.unprojectedTypes': 'Este modelo tiene elementos que el editor todavía no dibuja: {types}. Se conservan intactos en disco.',
  'hosts.ide.referencedModelNotFound': 'No encuentro el modelo de {project}. Clónalo al lado de este repositorio, o dale un path a la referencia.',
  'hosts.ideFs.readOnlyReference': 'El modelo de otro proyecto se lee, no se escribe',

  'hosts.default.project': 'proyecto',
};
