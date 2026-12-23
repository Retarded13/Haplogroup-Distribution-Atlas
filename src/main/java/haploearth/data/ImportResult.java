package haploearth.data;

import haploearth.model.Dataset;
import java.nio.file.Path;
import java.util.List;

public record ImportResult(Dataset dataset, Path source, int rowsRead, int rowsImported, int rowsSkipped, List<String> warnings) { }
