import java.security.MessageDigest
import java.util.Base64
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RelativePath
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Unpacks Monaco's browser build into an assets directory after checking its hash. */
@CacheableTask
abstract class PrepareMonacoAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archive: ConfigurableFileCollection

    /** The "sha512-..." integrity string published by the npm registry. */
    @get:Input
    abstract val integrity: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun unpack() {
        val tarball = archive.singleFile
        val digest = MessageDigest.getInstance("SHA-512").digest(tarball.readBytes())
        val actual = "sha512-" + Base64.getEncoder().encodeToString(digest)
        if (actual != integrity.get()) {
            throw GradleException("Monaco tarball hash mismatch: expected ${integrity.get()}, got $actual")
        }
        files.sync {
            from(archives.tarTree(tarball)) {
                include("package/min/vs/**", "package/LICENSE", "package/ThirdPartyNotices.txt")
                eachFile {
                    val kept = relativePath.segments.drop(if (relativePath.segments[1] == "min") 2 else 1)
                    relativePath = RelativePath(true, "editor", "monaco", *kept.toTypedArray())
                }
                includeEmptyDirs = false
            }
            into(outputDirectory)
        }
    }
}
