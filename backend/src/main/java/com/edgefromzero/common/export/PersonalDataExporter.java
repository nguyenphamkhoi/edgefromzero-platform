package com.edgefromzero.common.export;

import java.util.UUID;

/**
 * One module's part of a member's data export (IDN-12, plan decision 20). Each module implements it in its {@code facade}
 * package and registers it as a Spring bean; identity collects every bean and writes {@code <section>.json} into the ZIP.
 *
 * <p>An exporter only reads, returns the data of {@code userId} alone and never a secret, a hash or a token. Its
 * {@link #section()} name is unique and lower-case.
 */
public interface PersonalDataExporter {

    /** The name of the section, also the file name without {@code .json}, for example {@code notification}. */
    String section();

    /** The member's data of this module; reads only. */
    ExportPart export(UUID userId);
}
