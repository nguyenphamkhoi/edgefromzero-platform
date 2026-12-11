import type { components } from '../../../shared/types/api';

/** An Instrument as its owner sees it (`listMyInstruments`); sizes and values are decimal strings. */
export type Instrument = components['schemas']['InstrumentView'];
export type InstrumentPage = components['schemas']['InstrumentPage'];
export type InstrumentRequest = components['schemas']['InstrumentRequest'];
export type UpdateInstrumentRequest = components['schemas']['UpdateInstrumentRequest'];
