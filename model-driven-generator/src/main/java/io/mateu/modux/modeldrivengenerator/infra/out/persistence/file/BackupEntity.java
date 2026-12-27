package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * The copies of an environment's data: its databases and the files it keeps itself, in an
 * S3-compatible bucket somewhere else. The keys of the bucket are never here: they are in the
 * environment's secrets.
 */
public record BackupEntity(
        /** Where the copies go: a bucket that is not in the cluster they protect. */
        String bucket,
        /** The provider's address; null = AWS's own for the region. */
        String endpoint,
        String region,
        /** The folder of the bucket; null = the project and the environment. */
        String folder,
        /** When a copy is made, as a cron in UTC; null = every night at 3. What came after the last one is what can be lost. */
        String schedule,
        /** How many days a copy is kept; null = 30. */
        Integer keepDays,
        /** When the last copy is restored somewhere apart to see that it works, as a cron in UTC; null = Sundays at 5. */
        String checkSchedule
) {

    /** Whether there is somewhere to leave the copies. */
    public boolean usable() {
        return bucket != null && !bucket.isBlank();
    }
}
