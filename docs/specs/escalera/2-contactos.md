# 2. Agenda de contactos

Una asociación de vecinos guarda los teléfonos en una libreta. Quiere tenerlos en un sitio donde cualquiera de la
junta pueda buscarlos.

## Palabras del negocio

- **Contacto:** una persona o una empresa, con nombre, teléfono, correo y notas.
- **Tipo:** vecino, proveedor o ayuntamiento.

## Qué tiene que hacer

- **RF-01.** Dar de alta, ver, cambiar y borrar contactos.
- **RF-02.** El nombre es obligatorio, y también al menos un teléfono o un correo.
- **RF-03.** Un correo mal escrito no se admite.
- **RF-04.** Buscar por una parte del nombre y filtrar por tipo.
- **RF-05.** No puede haber dos contactos con el mismo correo.

## Fuera de alcance

Usuarios y permisos: de momento lo usa la junta desde un ordenador.

## Cómo se comprueba

1. Doy de alta «Fontanería Ruiz», proveedor, solo con teléfono: se guarda.
2. Doy de alta «Ana» sin teléfono ni correo: se rechaza y dice por qué.
3. Pongo de correo «ana@»: se rechaza.
4. Busco «ruiz» y sale la fontanería.
5. Uso un correo que ya tiene otro contacto: se rechaza.
